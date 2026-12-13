package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 회의록의 할 일 등록과 회의 뒤에 이어서 하는 일을 테스트용 DB에서 확인한다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class FollowupApiTest {

	private static final String URL = "/api/meetings";
	private static final String MINUTES = """
			## 요약
			견적서와 회의실을 논의했다.

			## 할 일
			- 김민수: 견적서 보내기 (기한: 다음 주 화요일)
			- 회의실 예약 확인
			- 회의실 예약 확인
			- 없음""";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private SettingsStore settings;

	@Autowired
	private FollowupService followup;

	@MockitoSpyBean
	private EventHub hub;

	@MockitoBean
	private AiService ai;

	@MockitoBean
	private SttEngine stt;

	private final JsonMapper mapper = JsonMapper.builder().build();

	@BeforeEach
	void setUp() {
		when(stt.status()).thenReturn(new SttStatus(SttStatus.STOPPED, null));
	}

	private JsonNode send(MockHttpServletRequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private int meeting(String title, String minutes) throws Exception {
		int id = send(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"" + title + "\"}"), 201)
				.get("id").intValue();
		jdbc.update("update meetings set minutes = ? where id = ?", minutes, id);
		return id;
	}

	private List<Map<String, Object>> tasksOf(int meetingId) {
		return jdbc.queryForList(
				"select title, assignee, notes, status, position from tasks where meeting_id = ? order by position",
				meetingId);
	}

	private void after(boolean tasks) {
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), base.recordingsDir(),
				new AppSettings.After(tasks, false, false)));
	}

	@Test
	@DisplayName("할 일 등록: 회의록의 할 일 항목이 그 회의의 할 일로 등록되고, 다시 하면 새로 등록하지 않는다")
	void importTasks() throws Exception {
		int id = meeting("주간 회의", MINUTES);
		Double before = jdbc.queryForObject("select coalesce(max(position), 0) from tasks", Double.class);

		assertThat(send(post(URL + "/" + id + "/tasks/import"), 200).get("added").intValue()).isEqualTo(2);

		List<Map<String, Object>> tasks = tasksOf(id);
		assertThat(tasks).extracting(task -> task.get("title")).containsExactly("견적서 보내기", "회의실 예약 확인");
		assertThat(tasks.get(0)).containsEntry("assignee", "김민수").containsEntry("notes", "기한: 다음 주 화요일")
				.containsEntry("status", "todo").containsEntry("position", before + 1);
		assertThat(tasks.get(1)).containsEntry("assignee", "").containsEntry("notes", "").containsEntry("position",
				before + 2);
		verify(hub).publish(eq("tasksChanged"), any());
		// 할 일 목록에서 어느 회의에서 나왔는지 보인다.
		JsonNode listed = send(get("/api/tasks"), 200);
		assertThat(listed.valueStream().filter(task -> task.get("title").asString().equals("견적서 보내기")).findFirst()
				.orElseThrow().get("meetingId").intValue()).isEqualTo(id);

		// 다시 하면 새로 등록하지 않는다. 회의록에 항목이 늘면 그것만 등록한다.
		assertThat(send(post(URL + "/" + id + "/tasks/import"), 200).get("added").intValue()).isZero();
		jdbc.update("update meetings set minutes = minutes || E'\\n- 이영희: 자료 정리' where id = ?", id);
		assertThat(send(post(URL + "/" + id + "/tasks/import"), 200).get("added").intValue()).isEqualTo(1);
		assertThat(tasksOf(id)).hasSize(3);

		send(post(URL + "/2147483647/tasks/import"), 404);
	}

	@Test
	@DisplayName("회의가 끝나면: 설정이 켜져 있으면 할 일을 등록하고 화면에 알린다")
	void afterMeeting_등록() throws Exception {
		after(true);
		int id = meeting("주간 회의", MINUTES);

		followup.afterMeeting(id);

		assertThat(tasksOf(id)).hasSize(2);
		verify(hub).publish(eq("tasksChanged"), any());
		verify(hub).publish("notice", Map.of("message", "\"주간 회의\" 회의 정리를 마쳤습니다: 할 일 2건 등록"));
	}

	@Test
	@DisplayName("회의가 끝나면: 설정이 꺼져 있거나, 회의록이 없거나, 등록할 것이 없으면 아무것도 하지 않는다")
	void afterMeeting_건너뜀() throws Exception {
		after(false);
		int off = meeting("꺼 둔 회의", MINUTES);
		followup.afterMeeting(off);
		assertThat(tasksOf(off)).isEmpty();

		after(true);
		int empty = meeting("회의록 없는 회의", "");
		int none = meeting("할 일 없는 회의", "## 요약\n내용\n\n## 할 일\n- 없음");
		followup.afterMeeting(empty);
		followup.afterMeeting(none);
		followup.afterMeeting(2147483647);

		assertThat(tasksOf(empty)).isEmpty();
		assertThat(tasksOf(none)).isEmpty();
		verify(hub, never()).publish(eq("notice"), any());
		verify(hub, never()).publish(eq("tasksChanged"), any());
	}
}
