package io.github.kchmin.onebyone.scrum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 스프린트 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class SprintApiTest {

	private static final String URL = "/api/sprints";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	private final JsonMapper mapper = JsonMapper.builder().build();

	private JsonNode send(MockHttpServletRequestBuilder request, String json, int expected) throws Exception {
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
		entityManager.flush();
		entityManager.clear();
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private int sprint(String name, String start, String end) throws Exception {
		return send(post(URL), "{\"name\":\"" + name + "\",\"startDate\":\"" + start + "\",\"endDate\":\"" + end + "\"}", 201)
				.get("id").intValue();
	}

	private int task(String title, int sprintId, String status) throws Exception {
		return send(post("/api/tasks"),
				"{\"title\":\"" + title + "\",\"sprintId\":" + sprintId + ",\"status\":\"" + status + "\"}", 201).get("id")
				.intValue();
	}

	private Integer sprintOf(int taskId) {
		return jdbc.queryForObject("select sprint_id from tasks where id = ?", Integer.class, taskId);
	}

	@Test
	@DisplayName("스프린트를 만들면 예정 상태이고, 날짜는 DB에 적은 그대로 들어간다")
	void create_기본값과_날짜() throws Exception {
		JsonNode created = send(post(URL),
				"{\"name\":\"  1월 1차  \",\"goal\":\"검색 완성\",\"startDate\":\"2027-01-04\",\"endDate\":\"2027-01-17\"}", 201);

		assertThat(created.get("name").asString()).isEqualTo("1월 1차");
		assertThat(created.get("goal").asString()).isEqualTo("검색 완성");
		assertThat(created.get("status").asString()).isEqualTo("planned");
		assertThat(created.get("startDate").asString()).isEqualTo("2027-01-04");
		assertThat(jdbc.queryForObject("select start_date::text || '~' || end_date::text from sprints where id = ?",
				String.class, created.get("id").intValue())).isEqualTo("2027-01-04~2027-01-17");
	}

	@Test
	@DisplayName("이름이 없으면 '새 스프린트', 날짜가 뒤바뀌면 바로잡고, 기간이 없으면 거절한다")
	void create_이름과_기간() throws Exception {
		JsonNode created = send(post(URL), "{\"startDate\":\"2027-02-10\",\"endDate\":\"2027-02-01\"}", 201);
		assertThat(created.get("name").asString()).isEqualTo("새 스프린트");
		assertThat(created.get("startDate").asString()).isEqualTo("2027-02-01");
		assertThat(created.get("endDate").asString()).isEqualTo("2027-02-10");

		JsonNode error = send(post(URL), "{\"name\":\"기간 없음\"}", 400);
		assertThat(error.get("message").asString()).isEqualTo("스프린트 기간을 입력하세요.");
	}

	@Test
	@DisplayName("목록은 최근에 시작하는 것부터 나온다")
	void list_시작일_역순() throws Exception {
		jdbc.update("delete from sprints");
		int older = sprint("이전", "2027-01-01", "2027-01-14");
		int newer = sprint("다음", "2027-01-15", "2027-01-28");

		JsonNode list = send(get(URL), null, 200);

		assertThat(list.valueStream().map(s -> s.get("id").intValue()).toList()).containsExactly(newer, older);
	}

	@Test
	@DisplayName("보낸 항목만 바뀌고, 이름을 비우면 '이름 없는 스프린트'가 된다")
	void update_보낸_항목만() throws Exception {
		int id = sprint("원래 이름", "2027-01-04", "2027-01-17");

		JsonNode goalOnly = send(patch(URL + "/" + id), "{\"goal\":\"목표만\"}", 200);
		assertThat(goalOnly.get("name").asString()).isEqualTo("원래 이름");
		assertThat(goalOnly.get("goal").asString()).isEqualTo("목표만");
		assertThat(goalOnly.get("endDate").asString()).isEqualTo("2027-01-17");

		JsonNode renamed = send(patch(URL + "/" + id), "{\"name\":\"  \",\"endDate\":\"2027-01-01\"}", 200);
		assertThat(renamed.get("name").asString()).isEqualTo("이름 없는 스프린트");
		// 종료일이 시작일보다 앞서면 둘을 바꾼다.
		assertThat(renamed.get("startDate").asString()).isEqualTo("2027-01-01");
		assertThat(renamed.get("endDate").asString()).isEqualTo("2027-01-04");

		send(patch(URL + "/" + id), "{\"status\":\"paused\"}", 400);
		send(patch(URL + "/-1"), "{\"name\":\"x\"}", 404);
	}

	@Test
	@DisplayName("진행 중인 스프린트는 하나만 둘 수 있다")
	void update_진행_중은_하나만() throws Exception {
		jdbc.update("update sprints set status = 'done' where status = 'active'");
		int first = sprint("먼저", "2027-01-04", "2027-01-17");
		int second = sprint("나중", "2027-01-18", "2027-01-31");
		send(patch(URL + "/" + first), "{\"status\":\"active\"}", 200);

		JsonNode error = send(patch(URL + "/" + second), "{\"status\":\"active\"}", 400);
		assertThat(error.get("message").asString()).isEqualTo("이미 진행 중인 스프린트가 있습니다: 먼저\n먼저 그 스프린트를 종료하세요.");

		// 이미 진행 중인 스프린트를 다시 진행 중으로 보내는 것은 괜찮다.
		send(patch(URL + "/" + first), "{\"status\":\"active\",\"goal\":\"그대로\"}", 200);
	}

	@Test
	@DisplayName("종료하면 끝내지 못한 할 일만 백로그로 돌아가고, 끝낸 일은 스프린트에 남는다")
	void complete_끝내지_못한_일은_백로그로() throws Exception {
		int id = sprint("끝낼 스프린트", "2027-01-04", "2027-01-17");
		int todo = task("아직", id, "todo");
		int doing = task("하는 중", id, "doing");
		int done = task("끝냄", id, "done");

		JsonNode result = send(post(URL + "/" + id + "/complete"), null, 200);

		assertThat(result.get("moved").intValue()).isEqualTo(2);
		assertThat(sprintOf(todo)).isNull();
		assertThat(sprintOf(doing)).isNull();
		assertThat(sprintOf(done)).isEqualTo(id);
		assertThat(jdbc.queryForObject("select status from sprints where id = ?", String.class, id)).isEqualTo("done");
		JsonNode task = send(get("/api/tasks/" + todo), null, 200);
		assertThat(task.get("sprintId").isNull()).isTrue();
		send(post(URL + "/-1/complete"), null, 404);
	}

	@Test
	@DisplayName("스프린트를 지우면 들어 있던 할 일은 지워지지 않고 백로그로 돌아간다")
	void delete_할_일은_남는다() throws Exception {
		int id = sprint("지울 스프린트", "2027-01-04", "2027-01-17");
		int done = task("끝낸 일", id, "done");
		int todo = task("남은 일", id, "todo");

		send(delete(URL + "/" + id), null, 204);

		assertThat(jdbc.queryForObject("select count(*) from sprints where id = ?", Integer.class, id)).isZero();
		assertThat(sprintOf(done)).isNull();
		assertThat(sprintOf(todo)).isNull();
		assertThat(send(get("/api/tasks/" + done), null, 200).get("status").asString()).isEqualTo("done");
		send(delete(URL + "/" + id), null, 204);
	}

	@Test
	@DisplayName("없는 스프린트에는 할 일을 넣을 수 없고, 백로그로는 되돌릴 수 있다")
	void task_스프린트_옮기기() throws Exception {
		int id = sprint("옮길 곳", "2027-01-04", "2027-01-17");
		int taskId = send(post("/api/tasks"), "{\"title\":\"백로그의 일\",\"points\":3}", 201).get("id").intValue();

		JsonNode moved = send(patch("/api/tasks/" + taskId), "{\"sprintId\":" + id + ",\"status\":\"doing\"}", 200);
		assertThat(moved.get("sprintId").intValue()).isEqualTo(id);
		assertThat(moved.get("points").intValue()).isEqualTo(3);
		assertThat(sprintOf(taskId)).isEqualTo(id);

		send(patch("/api/tasks/" + taskId), "{\"sprintId\":-1}", 400);
		JsonNode back = send(patch("/api/tasks/" + taskId), "{\"sprintId\":null}", 200);
		assertThat(back.get("sprintId").isNull()).isTrue();
		assertThat(back.get("status").asString()).isEqualTo("doing");
	}
}
