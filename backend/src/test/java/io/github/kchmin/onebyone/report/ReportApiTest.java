package io.github.kchmin.onebyone.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.mockito.ArgumentCaptor;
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
import io.github.kchmin.onebyone.ai.AiException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 업무 보고서를 테스트용 DB에서 확인한다. 테스트가 끝나면 되돌린다.
 * 테스트용 DB에 다른 자료가 있을 수 있어서, 아무도 쓰지 않을 먼 기간(2031년 3월)에 자료를 넣고 그 줄이 있는지만 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class ReportApiTest {

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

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

	private JsonNode create(String url, String body) throws Exception {
		return send(post(url).contentType(MediaType.APPLICATION_JSON).content(body), 201);
	}

	private String report(String from, String to, String title) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/report").param("from", from).param("to", to);
		return send(title == null ? request : request.param("title", title), 200).get("text").asString();
	}

	@Test
	@DisplayName("초안: DB의 할 일, 회의, 일정, 스프린트, 데일리 스크럼을 읽어 보고서로 쓴다")
	void build() throws Exception {
		int sprint = jdbc.queryForObject("""
				insert into sprints (name, goal, start_date, end_date, status)
				values ('보고서 스프린트', '견적 마무리', '2031-03-03', '2031-03-14', 'active') returning id""", Integer.class);
		int done = create("/api/tasks", "{\"title\":\"보고서용 끝낸 일\",\"assignee\":\"김민수\",\"points\":3,\"sprintId\":" + sprint + "}")
				.get("id").intValue();
		jdbc.update("update tasks set status = 'done', completed_at = '2031-03-04 11:00:00+09' where id = ?", done);
		int old = create("/api/tasks", "{\"title\":\"보고서용 예전에 끝낸 일\"}").get("id").intValue();
		jdbc.update("update tasks set status = 'done', completed_at = '2031-02-20 11:00:00+09' where id = ?", old);
		create("/api/tasks", "{\"title\":\"보고서용 하는 일\",\"status\":\"doing\",\"dueDate\":\"2031-03-12\",\"sprintId\":" + sprint + "}");
		create("/api/tasks", "{\"title\":\"보고서용 늦은 일\",\"dueDate\":\"2020-03-06\"}");
		int meeting = create("/api/meetings",
				"{\"title\":\"보고서용 회의\",\"place\":\"3층\",\"startedAt\":\"2031-03-04T01:30:00Z\",\"attendees\":[\"보고서김\",\"보고서이\"]}")
				.get("id").intValue();
		jdbc.update("update meetings set minutes = ? where id = ?", "## 요약\n견적서를 논의했다.\n\n## 결정 사항\n- 화요일까지 보낸다.", meeting);
		// 기간의 마지막 날 밤과 다음 날 새벽의 회의
		create("/api/meetings", "{\"title\":\"보고서용 마지막 날 회의\",\"startedAt\":\"2031-03-09T14:30:00Z\"}");
		create("/api/meetings", "{\"title\":\"보고서용 다음 날 회의\",\"startedAt\":\"2031-03-09T15:30:00Z\"}");
		jdbc.update("""
				insert into events (title, location, starts_at, ends_at, all_day) values
				('보고서용 워크숍', '제주', '2031-03-06 09:00+09', '2031-03-07 18:00+09', false),
				('보고서용 걸친 일정', '', '2031-02-27 09:00+09', '2031-03-03 10:00+09', false),
				('보고서용 다음 주 발표', '', '2031-03-11 14:00+09', null, false),
				('보고서용 지난 일정', '', '2031-02-20 09:00+09', null, false)""");
		jdbc.update("insert into scrum_logs (log_date, yesterday, today, blockers) values ('2031-03-04', '', '', '- 서버 권한 대기')");
		jdbc.update("insert into scrum_logs (log_date, yesterday, today, blockers) values ('2031-03-05', '', '', '   ')");

		String text = report("2031-03-03", "2031-03-09", "주간 업무 보고");

		assertThat(text).startsWith("# 주간 업무 보고 (2031.03.03 ~ 3.9)\n\n## 요약\n")
				.contains("- 보고서용 끝낸 일 (완료 3.4, 담당 김민수, 스프린트 보고서 스프린트)")
				.doesNotContain("보고서용 예전에 끝낸 일")
				.contains("- 보고서용 하는 일 (기한 3.12, 스프린트 보고서 스프린트)")
				.contains("## 기한이 지난 일\n").contains("- 보고서용 늦은 일 (기한 3.6)")
				.contains("### 보고서용 회의 (3.4 10:30, 3층, 참석 보고서김, 보고서이)\n견적서를 논의했다.\n\n결정 사항:\n- 화요일까지 보낸다.\n")
				.contains("### 보고서용 마지막 날 회의 (3.9 23:30)\n회의록 없음").doesNotContain("보고서용 다음 날 회의")
				.contains("- 3.6 ~ 3.7 보고서용 워크숍 (제주)").contains("- 2.27 ~ 3.3 보고서용 걸친 일정")
				.doesNotContain("보고서용 지난 일정")
				.contains("- 보고서 스프린트 (3.3 ~ 3.14, 진행 중): 완료 3점 / 전체 4점 (75%), 남은 일 1건\n  - 목표: 견적 마무리")
				.contains("## 막히는 점 (데일리 스크럼)\n- 3.4: 서버 권한 대기\n\n")
				.contains("## 이후 7일 예정 (3.10 ~ 3.16)\n").contains("- 할 일: 보고서용 하는 일 (기한 3.12, 스프린트 보고서 스프린트)")
				.contains("- 일정: 3.11 14:00 보고서용 다음 주 발표").endsWith("\n");
		// 날짜의 앞뒤가 바뀌어도 같은 보고서다. 제목을 주지 않으면 "업무 보고"
		assertThat(report("2031-03-09", "2031-03-03", "주간 업무 보고")).isEqualTo(text);
		assertThat(report("2031-03-03", "2031-03-09", null)).startsWith("# 업무 보고 (2031.03.03 ~ 3.9)\n");
	}

	@Test
	@DisplayName("초안: 기간이 날짜가 아니면 거절한다")
	void build_기간_오류() throws Exception {
		assertThat(send(get("/api/report").param("from", "2031-3-3").param("to", "2031-03-09"), 400).get("message")
				.asString()).isEqualTo("기간을 다시 골라 주세요.");
		send(get("/api/report").param("from", "2031-03-03"), 400);
		send(get("/api/report"), 400);
	}

	@Test
	@DisplayName("다듬기: 초안을 자료로 모델에 주고, 쓴 글을 돌려준다 (코드 블록 표시는 벗긴다)")
	void polish() throws Exception {
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			request.onText().accept("# 주간 업무 보고");
			return "```markdown\n# 주간 업무 보고\n\n## 1. 주요 성과\n- 견적서 발송\n```";
		});
		String draft = "# 주간 업무 보고 (2031.03.03 ~ 3.9)\n\n## 완료한 일\n- 견적서 보내기\n";

		JsonNode response = send(post("/api/report/polish").contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(Map.of("draft", draft))), 200);

		assertThat(response.get("text").asString()).isEqualTo("# 주간 업무 보고\n\n## 1. 주요 성과\n- 견적서 발송");
		ArgumentCaptor<GenerateRequest> request = ArgumentCaptor.forClass(GenerateRequest.class);
		verify(ai).generate(request.capture());
		assertThat(request.getValue().system()).startsWith("당신은 업무 보고서를 정리하는 담당자입니다.")
				.contains("- 내용이 없는 항목은 \"- 해당 없음\"이라고 씁니다.").endsWith("## 5. 다음 계획");
		assertThat(request.getValue().user()).isEqualTo("[자료]\n" + draft);
		verify(hub).publish("reportProgress", Map.of("text", "# 주간 업무 보고"));
	}

	@Test
	@DisplayName("다듬기: 초안이 비었으면 모델을 부르지 않고, 모델이 실패하면 이유를 그대로 알린다")
	void polish_오류() throws Exception {
		send(post("/api/report/polish").contentType(MediaType.APPLICATION_JSON).content("{\"draft\":\"  \"}"), 400);
		send(post("/api/report/polish").contentType(MediaType.APPLICATION_JSON).content("{}"), 400);
		verify(ai, never()).generate(any());

		when(ai.generate(any())).thenThrow(new AiException("Ollama에 연결할 수 없습니다."));
		JsonNode error = send(post("/api/report/polish").contentType(MediaType.APPLICATION_JSON).content("{\"draft\":\"초안\"}"),
				400);
		assertThat(error.get("code").asString()).isEqualTo("ai_failed");
		assertThat(error.get("message").asString()).isEqualTo("Ollama에 연결할 수 없습니다.");
	}
}
