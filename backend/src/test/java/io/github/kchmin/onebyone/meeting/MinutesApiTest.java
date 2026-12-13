package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.github.kchmin.onebyone.TestDatabase;
import io.github.kchmin.onebyone.ai.AiCancelledException;
import io.github.kchmin.onebyone.ai.AiException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 회의록 작성을 테스트용 DB에서 확인한다. 글쓰기 모델은 가짜를 쓴다(실제 모델을 부르지 않는다). */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class MinutesApiTest {

	private static final String URL = "/api/meetings";
	private static final String MINUTES = "## 요약\n견적서를 보내기로 했다.\n\n## 할 일\n- 김민수: 견적서 보내기";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MinutesService minutes;

	@MockitoBean
	private AiService ai;

	@MockitoBean
	private SttEngine stt;

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final List<Integer> created = new ArrayList<>();

	@BeforeEach
	void setUp() {
		when(stt.status()).thenReturn(new SttStatus(SttStatus.STOPPED, null));
	}

	/** 회의록은 다른 연결에서 쓰므로 @Transactional로 되돌릴 수 없다. 만든 회의를 직접 지운다. */
	@AfterEach
	void cleanUp() {
		for (Integer id : created) {
			jdbc.update("delete from meetings where id = ?", id);
		}
	}

	private JsonNode send(MockHttpServletRequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private int meeting(String json) throws Exception {
		int id = send(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), 201).get("id").intValue();
		created.add(id);
		return id;
	}

	private int segment(int meetingId, int startMs, String text) {
		return jdbc.queryForObject(
				"insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, ?, ?, ?) returning id",
				Integer.class, meetingId, startMs, startMs + 1000, text);
	}

	private Map<String, Object> row(int id) {
		return jdbc.queryForMap("select minutes, minutes_segment_id from meetings where id = ?", id);
	}

	private List<GenerateRequest> requests(int count) {
		ArgumentCaptor<GenerateRequest> captor = ArgumentCaptor.forClass(GenerateRequest.class);
		verify(ai, times(count)).generate(captor.capture());
		return captor.getAllValues();
	}

	@Test
	@DisplayName("마무리: 회의 정보와 발언 기록을 모델에 주고, 쓴 회의록과 어디까지 반영했는지를 저장한다")
	void finish_회의록_작성() throws Exception {
		int id = meeting("{\"title\":\"주간 회의\",\"place\":\"3층 회의실\",\"attendees\":[\"김민수\",\"이영희\"]}");
		segment(id, 2000, "다음 주 화요일까지 견적서를 보내겠습니다.");
		int last = segment(id, 65_000, "회의실 예약은 제가 확인하겠습니다.");
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			request.onText().accept("## 요약");
			return "```markdown\n" + MINUTES + "\n- 박지어낸: 회의실 예약 (기한: 없음)\n```";
		});

		minutes.finish(id);

		GenerateRequest request = requests(1).get(0);
		assertThat(request.system()).startsWith("당신은 회의 내용을 정확하게 정리하는 회의록 작성 담당자입니다.").contains("## 할 일");
		assertThat(request.user()).contains("[회의 정보]\n제목: 주간 회의\n일시: ", "장소: 3층 회의실\n참석자: 김민수, 이영희\n",
				"[지금까지의 회의록]\n(아직 없음)\n",
				"[새로 추가된 발언 기록]\n[00:02] 다음 주 화요일까지 견적서를 보내겠습니다.\n[01:05] 회의실 예약은 제가 확인하겠습니다.\n")
				.doesNotContain("위치:");
		// 코드 블록 표시를 벗기고, 지어낸 담당자와 내용 없는 기한을 걷어 낸다.
		assertThat(row(id).get("minutes")).isEqualTo(MINUTES + "\n- 회의실 예약");
		assertThat(row(id).get("minutes_segment_id")).isEqualTo(last);
		JsonNode state = send(get(URL + "/" + id + "/minutes"), 200);
		assertThat(state.get("running").asBoolean()).isFalse();
		assertThat(state.get("text").asString()).isEqualTo(MINUTES + "\n- 회의실 예약");
		assertThat(state.get("error").isNull()).isTrue();

		// 새 발언이 없으면 다시 쓰지 않는다.
		minutes.finish(id);
		requests(1);
	}

	@Test
	@DisplayName("발언이 많으면 나눠서 쓰고, 다음 분량에는 앞에서 쓴 회의록을 함께 준다")
	void finish_나눠_쓰기() throws Exception {
		int id = meeting("{\"title\":\"긴 회의\"}");
		String long1 = "가".repeat(2000);
		String long2 = "나".repeat(1500);
		segment(id, 1000, long1);
		int second = segment(id, 2000, long2);
		int third = segment(id, 3000, "마지막 발언");
		when(ai.generate(any())).thenReturn("첫 회의록", "둘째 회의록");

		minutes.finish(id);

		List<GenerateRequest> requests = requests(2);
		assertThat(requests.get(0).user()).contains(long1, long2).doesNotContain("마지막 발언").contains("(아직 없음)");
		assertThat(requests.get(1).user()).contains("[지금까지의 회의록]\n첫 회의록\n", "[00:03] 마지막 발언")
				.doesNotContain(long1);
		assertThat(second).isLessThan(third);
		assertThat(row(id).get("minutes")).isEqualTo("둘째 회의록");
		assertThat(row(id).get("minutes_segment_id")).isEqualTo(third);
	}

	@Test
	@DisplayName("녹음 중: 새 발언이 200자 넘게 쌓였을 때만 한 번 고쳐 쓴다")
	void update_녹음_중() throws Exception {
		int id = meeting("{\"title\":\"녹음 중 회의\"}");
		segment(id, 1000, "짧은 발언");
		when(ai.generate(any())).thenReturn("회의록");

		minutes.update(id, false);
		verify(ai, never()).generate(any());
		assertThat(send(get(URL + "/" + id + "/minutes"), 200).get("running").asBoolean()).isFalse();

		int last = segment(id, 2000, "다".repeat(200));
		minutes.update(id, false);

		requests(1);
		assertThat(row(id).get("minutes")).isEqualTo("회의록");
		assertThat(row(id).get("minutes_segment_id")).isEqualTo(last);
	}

	@Test
	@DisplayName("모델이 실패하면 이유를 상태에 남기고, 쓰던 회의록은 그대로 둔다")
	void finish_실패() throws Exception {
		int id = meeting("{\"title\":\"실패 회의\"}");
		segment(id, 1000, "발언");
		jdbc.update("update meetings set minutes = '앞서 쓴 회의록' where id = ?", id);
		when(ai.generate(any())).thenThrow(new AiException("Ollama에 연결할 수 없습니다."));

		minutes.finish(id);

		JsonNode state = send(get(URL + "/" + id + "/minutes"), 200);
		assertThat(state.get("running").asBoolean()).isFalse();
		assertThat(state.get("error").asString()).isEqualTo("Ollama에 연결할 수 없습니다.");
		assertThat(row(id).get("minutes")).isEqualTo("앞서 쓴 회의록");
		assertThat(row(id).get("minutes_segment_id")).isEqualTo(0);
	}

	@Test
	@DisplayName("다시 만들기: 쓰던 것을 멈추고 회의록을 비운 뒤 발언 기록 전체로 다시 쓴다")
	void regenerate() throws Exception {
		int id = meeting("{\"title\":\"다시 만들 회의\"}");
		segment(id, 1000, "첫 발언");
		int last = segment(id, 2000, "둘째 발언");
		jdbc.update("update meetings set minutes = '낡은 회의록', minutes_segment_id = ? where id = ?", last, id);
		CountDownLatch started = new CountDownLatch(1);
		when(ai.generate(any())).thenAnswer(call -> {
			// 첫 번째 글쓰기는 멈출 때까지 끝나지 않는다.
			GenerateRequest request = call.getArgument(0);
			started.countDown();
			while (!request.cancel().isCancelled()) {
				Thread.sleep(10);
			}
			throw new AiCancelledException();
		}).thenReturn("새 회의록");
		jdbc.update("update meetings set minutes_segment_id = 0 where id = ?", id);
		Thread first = Thread.ofVirtual().start(() -> minutes.finish(id));
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(send(get(URL + "/" + id + "/minutes"), 200).get("running").asBoolean()).isTrue();

		send(post(URL + "/" + id + "/minutes/regenerate"), 202);

		first.join(5000);
		for (int i = 0; i < 100 && !"새 회의록".equals(row(id).get("minutes")); i++) {
			Thread.sleep(50);
		}
		assertThat(row(id).get("minutes")).isEqualTo("새 회의록");
		assertThat(row(id).get("minutes_segment_id")).isEqualTo(last);
		List<GenerateRequest> requests = requests(2);
		// 낡은 회의록은 넘기지 않고 처음부터 쓴다.
		assertThat(requests.get(1).user()).contains("(아직 없음)", "첫 발언", "둘째 발언").doesNotContain("낡은 회의록");
		JsonNode state = send(get(URL + "/" + id + "/minutes"), 200);
		assertThat(state.get("running").asBoolean()).isFalse();
		assertThat(state.get("error").isNull()).isTrue();
	}

	@Test
	@DisplayName("다시 만들기: 녹음 중인 회의와 없는 회의는 거절한다")
	void regenerate_거절() throws Exception {
		int id = meeting("{\"title\":\"녹음 중\"}");
		send(post(URL + "/" + id + "/recording/start"), 204);
		try {
			assertThat(send(post(URL + "/" + id + "/minutes/regenerate"), 400).get("message").asString())
					.isEqualTo("녹음 중에는 다시 생성할 수 없습니다.");
		} finally {
			send(post(URL + "/" + id + "/recording/stop?durationMs=1"), 200);
			String audio = jdbc.queryForObject("select audio_path from meetings where id = ?", String.class, id);
			send(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(URL + "/" + id), 204);
			assertThat(java.nio.file.Path.of(audio)).doesNotExist();
		}
		send(post(URL + "/2147483647/minutes/regenerate"), 404);
		assertThat(send(get(URL + "/2147483647/minutes"), 200)).isNull();
	}

	@Test
	@DisplayName("내보내기: 회의 정보, 회의록, 발언 기록을 Markdown 파일로 내려받는다 (녹음 파일 경로는 넣지 않는다)")
	void export() throws Exception {
		int id = meeting(
				"{\"title\":\"주간/회의: 12월?\",\"startedAt\":\"2026-12-03T07:04:05Z\",\"attendees\":[\"김민수\"]}");
		segment(id, 65_000, "견적서를 보내겠습니다.");
		jdbc.update("update meetings set minutes = ?, audio_path = 'C:\\secret\\a.webm' where id = ?", "\n" + MINUTES + "\n",
				id);

		MockHttpServletResponse response = mvc.perform(get(URL + "/" + id + "/minutes/export"))
				.andExpect(status().isOk()).andReturn().getResponse();

		assertThat(response.getContentType()).isEqualTo("text/markdown;charset=UTF-8");
		String disposition = response.getHeader(HttpHeaders.CONTENT_DISPOSITION);
		assertThat(disposition).startsWith("attachment;").contains("filename*=UTF-8''");
		assertThat(java.net.URLDecoder.decode(disposition.substring(disposition.indexOf("''") + 2), StandardCharsets.UTF_8))
				.matches("202612\\d\\d_주간_회의_ 12월_\\.md");
		String body = response.getContentAsString(StandardCharsets.UTF_8);
		assertThat(body).startsWith("# 주간/회의: 12월?\n\n- 일시: 2026. 12. ").contains("\n- 장소: -\n- 위치: -\n- 참석자: 김민수\n\n"
				+ MINUTES + "\n\n---\n\n## 발언 기록\n\n- [01:05] 견적서를 보내겠습니다.\n").doesNotContain("secret", "녹음 파일");

		send(get(URL + "/2147483647/minutes/export"), 404);
	}

	@Test
	@DisplayName("직접 고치기: 회의록을 고쳐 저장하면 그대로 남는다")
	void 직접_고치기() throws Exception {
		int id = meeting("{\"title\":\"고칠 회의\"}");

		JsonNode updated = send(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(URL + "/" + id)
				.contentType(MediaType.APPLICATION_JSON).content("{\"minutes\":\"## 요약\\n직접 쓴 글\"}"), 200);

		assertThat(updated.get("minutes").asString()).isEqualTo("## 요약\n직접 쓴 글");
		assertThat(row(id).get("minutes")).isEqualTo("## 요약\n직접 쓴 글");
		verify(ai, never()).generate(any());
	}
}
