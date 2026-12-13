package io.github.kchmin.onebyone.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import tools.jackson.databind.json.JsonMapper;

/** 할 일 알림을 테스트용 DB에서 확인한다. 테스트가 끝나면 DB에 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class AlertApiTest {

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private AlertService service;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ApplicationContext context;

	private final JsonMapper mapper = JsonMapper.builder().build();

	@BeforeEach
	void clear() {
		service.dismissAll();
	}

	private int newTask(String title, Instant remindAt) throws Exception {
		String json = mapper.writeValueAsString(Map.of("title", title, "remindAt", remindAt.toString(), "dueDate",
				"2026-12-31", "startTime", "14:00", "priority", 2));
		String body = mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return mapper.readTree(body).get("id").intValue();
	}

	private Map<String, Object> row(int id) {
		return jdbc.queryForMap(
				"select status, remind_at, reminded_at, completed_at, remind_at > now() as later from tasks where id = ?",
				id);
	}

	private static Instant ago(int minutes) {
		return Instant.now().minus(minutes, ChronoUnit.MINUTES);
	}

	@Test
	@DisplayName("테스트에서는 알림을 주기적으로 확인하지 않는다")
	void 스케줄러는_테스트에서_꺼져_있다() {
		assertThat(context.getBeansOfType(AlertScheduler.class)).isEmpty();
	}

	@Test
	@DisplayName("알림 시각이 지난 할 일만 알림에 오르고, 30분 안에는 다시 오르지 않는다")
	void check_시각이_된_할_일_한_번만() throws Exception {
		int due = newTask("지난 알림", ago(5));
		newTask("아직 아님", Instant.now().plus(1, ChronoUnit.HOURS));

		assertThat(service.check()).isTrue();
		assertThat(service.check()).isFalse();

		mvc.perform(get("/api/alerts")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id").value(due)).andExpect(jsonPath("$[0].title").value("지난 알림"))
				.andExpect(jsonPath("$[0].dueDate").value("2026-12-31"))
				.andExpect(jsonPath("$[0].startTime").value("14:00")).andExpect(jsonPath("$[0].priority").value(2));
		assertThat(row(due).get("reminded_at")).isNotNull();
	}

	@Test
	@DisplayName("확인해도 끝내지 않았으면 30분 뒤에 다시 알린다")
	void check_확인_뒤_30분이_지나면_다시() throws Exception {
		int id = newTask("반복 알림", ago(90));
		service.check();
		mvc.perform(post("/api/alerts/" + id + "/dismiss")).andExpect(status().isNoContent());
		assertThat(service.list()).isEmpty();

		jdbc.update("update tasks set reminded_at = now() - interval '29 minutes' where id = ?", id);
		assertThat(service.check()).isFalse();
		jdbc.update("update tasks set reminded_at = now() - interval '31 minutes' where id = ?", id);
		assertThat(service.check()).isTrue();
		assertThat(service.list()).extracting(TaskAlert::id).containsExactly(id);
	}

	@Test
	@DisplayName("끝낸 할 일은 알리지 않는다")
	void check_끝낸_할_일_알리지_않는다() throws Exception {
		int id = newTask("끝낸 일", ago(5));
		jdbc.update("update tasks set status = 'done' where id = ?", id);

		assertThat(service.check()).isFalse();
	}

	@Test
	@DisplayName("알림은 알림 시각이 이른 순서로 나오고, 모두 확인하면 비워진다")
	void list_시각_순서와_모두_확인() throws Exception {
		int later = newTask("나중", ago(5));
		int earlier = newTask("먼저", ago(50));
		service.check();

		assertThat(service.list()).extracting(TaskAlert::id).containsExactly(earlier, later);
		mvc.perform(post("/api/alerts/dismiss")).andExpect(status().isNoContent());
		mvc.perform(get("/api/alerts")).andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	@DisplayName("몇 분 뒤로 미루면 알림 시각이 뒤로 가고 알림에서 빠진다")
	void snooze_알림_시각을_미룬다() throws Exception {
		int id = newTask("미룰 일", ago(5));
		service.check();

		mvc.perform(post("/api/alerts/" + id + "/snooze").contentType(MediaType.APPLICATION_JSON)
				.content("{\"minutes\":10}")).andExpect(status().isNoContent());

		assertThat(service.list()).isEmpty();
		Map<String, Object> row = row(id);
		assertThat(row.get("later")).isEqualTo(true);
		assertThat(row.get("reminded_at")).isNull();
		assertThat(service.check()).isFalse();
	}

	@Test
	@DisplayName("알림에서 완료 처리하면 할 일이 끝나고 다시 알리지 않는다")
	void complete_완료_처리() throws Exception {
		int id = newTask("끝낼 일", ago(5));
		service.check();

		mvc.perform(post("/api/alerts/" + id + "/complete")).andExpect(status().isNoContent());

		assertThat(service.list()).isEmpty();
		Map<String, Object> row = row(id);
		assertThat(row.get("status")).isEqualTo("done");
		assertThat(row.get("completed_at")).isNotNull();
		jdbc.update("update tasks set reminded_at = now() - interval '2 hours' where id = ?", id);
		assertThat(service.check()).isFalse();
	}

	@Test
	@DisplayName("없는 할 일이나 분을 적지 않은 미루기는 거절한다")
	void snooze_잘못된_요청() throws Exception {
		mvc.perform(post("/api/alerts/-1/snooze").contentType(MediaType.APPLICATION_JSON).content("{\"minutes\":10}"))
				.andExpect(status().isNotFound());
		mvc.perform(post("/api/alerts/1/snooze").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/alerts/-1/complete")).andExpect(status().isNotFound());
	}
}
