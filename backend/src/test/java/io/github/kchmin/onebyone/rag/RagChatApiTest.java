package io.github.kchmin.onebyone.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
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
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import io.github.kchmin.onebyone.ai.AiCancelledException;
import io.github.kchmin.onebyone.ai.AiException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 문서 Q&A의 질문과 답을 테스트용 DB에서 확인한다. 글쓰기 모델은 가짜이고, 테스트가 끝나면 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class RagChatApiTest {

	private static final String RULES = "질답확인규정";
	private static final String OTHER = "질답확인기타";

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
	/** 가짜 모델이 받은 요청 */
	private final List<GenerateRequest> requests = new ArrayList<>();
	private String reply = "7일 이내에 할 수 있습니다 [1].";

	@BeforeEach
	void setUp() throws Exception {
		when(stt.status()).thenReturn(new SttStatus(SttStatus.STOPPED, null));
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			requests.add(request);
			request.onText().accept(reply);
			return reply;
		});
		addDoc("질답확인 환불 규정", "쿠폰환불은 구매한 날부터 7일 이내에 할 수 있다. 쿠폰환불할 때는 영수증이 있어야 한다.", RULES);
		addDoc("질답확인 주차 안내", "방문객주차는 지하 2층에 하고 주차권은 안내 데스크에서 받는다.", RULES);
		addDoc("질답확인 다른 분류의 환불", "쿠폰환불 문의는 고객센터 내선 1234번으로 한다.", OTHER);
	}

	private JsonNode send(RequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private void addDoc(String title, String text, String category) throws Exception {
		send(post("/api/rag/docs/text").contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(Map.of("title", title, "text", text, "category", category))), 201);
	}

	private JsonNode ask(String category, String question, int expected) throws Exception {
		return send(post("/api/rag/ask").contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(Map.of("category", category, "question", question))), expected);
	}

	private int countMessages(String category) {
		return jdbc.queryForObject("select count(*) from rag_messages where category = ?", Integer.class, category);
	}

	@Test
	@DisplayName("질문: 그 분류에서 찾은 대목만 모델에 보내고, 질문과 답을 저장해 돌려준다")
	void ask() throws Exception {
		JsonNode result = ask(RULES, "  쿠폰환불은 며칠 안에 돼?  ", 200);

		assertThat(result.get("cancelled").booleanValue()).isFalse();
		JsonNode question = result.get("messages").get(0);
		JsonNode answer = result.get("messages").get(1);
		assertThat(question.get("role").asString()).isEqualTo("user");
		assertThat(question.get("content").asString()).isEqualTo("쿠폰환불은 며칠 안에 돼?");
		assertThat(question.get("sources")).isEmpty();
		assertThat(answer.get("role").asString()).isEqualTo("assistant");
		assertThat(answer.get("content").asString()).isEqualTo(reply);
		assertThat(answer.get("category").asString()).isEqualTo(RULES);
		// 답에서 인용한 자료만 근거로 남는다.
		assertThat(answer.get("sources")).hasSize(1);
		JsonNode source = answer.get("sources").get(0);
		assertThat(source.get("n").intValue()).isEqualTo(1);
		assertThat(source.get("title").asString()).isEqualTo("질답확인 환불 규정");
		assertThat(source.get("kind").asString()).isEqualTo("doc");
		assertThat(source.get("text").asString()).startsWith("쿠폰환불은 구매한 날부터 7일 이내");
		assertThat(source.has("refId")).isFalse();

		GenerateRequest request = requests.get(0);
		assertThat(request.system()).isEqualTo(RagChatService.SYSTEM);
		assertThat(request.user()).startsWith("[검색 범위] \"" + RULES + "\" 분류\n\n[자료]\n[1] 문서: 질답확인 환불 규정\n쿠폰환불은 구매한")
				.endsWith("\n\n[질문]\n쿠폰환불은 며칠 안에 돼?").doesNotContain("고객센터").doesNotContain("[이전 대화]");
		verify(hub).publish(eq("ragProgress"), eq(Map.of("category", RULES, "text", reply)));
		// 기존 앱과 같은 모양으로 저장된다.
		assertThat(jdbc.queryForList("select role || ':' || jsonb_array_length(sources) from rag_messages where category = ? order by id",
				String.class, RULES)).containsExactly("user:0", "assistant:1");
		assertThat(jdbc.queryForObject("""
				select (sources->0->>'n') || '|' || (sources->0->>'kind') || '|' || (sources->0->>'docId') || '|' || jsonb_exists(sources->0, 'refId')
				from rag_messages where id = ?""", String.class, answer.get("id").intValue()))
				.isEqualTo("1|doc|" + source.get("docId").intValue() + "|false");
	}

	@Test
	@DisplayName("질문: 관련된 대목이 없으면 모델을 부르지 않고 찾지 못했다고 답한다")
	void ask_없음() throws Exception {
		JsonNode result = ask(RULES, "구내식당 메뉴 알려 줘", 200);

		assertThat(result.get("messages")).hasSize(2);
		assertThat(result.get("messages").get(1).get("content").asString()).isEqualTo(
				"\"" + RULES + "\" 분류에서 질문과 관련된 내용을 찾지 못했습니다. 다른 낱말로 물어보거나, 관련 문서를 이 분류에 등록해 주세요.");
		assertThat(result.get("messages").get(1).get("sources")).isEmpty();
		verify(ai, never()).generate(any());
		assertThat(countMessages(RULES)).isEqualTo(2);
	}

	@Test
	@DisplayName("이어지는 질문: 바로 앞 질문을 검색어에 보태고, 이전 대화를 모델에 함께 보낸다")
	void ask_이어지는_질문() throws Exception {
		ask(RULES, "쿠폰환불은 며칠 안에 돼?", 200);
		reply = "영수증이 있어야 합니다 [1].";

		JsonNode result = ask(RULES, "그때 뭐가 필요해?", 200);

		assertThat(result.get("messages").get(1).get("sources").get(0).get("title").asString()).isEqualTo("질답확인 환불 규정");
		assertThat(requests.get(1).user()).contains("[1] 문서: 질답확인 환불 규정")
				.contains("[이전 대화]\n사용자: 쿠폰환불은 며칠 안에 돼?\n도우미: 7일 이내에 할 수 있습니다 [1].\n\n[질문]\n그때 뭐가 필요해?");
		JsonNode listed = send(get("/api/rag/messages").param("category", RULES), 200);
		assertThat(listed.valueStream().map(m -> m.get("role").asString())).containsExactly("user", "assistant", "user",
				"assistant");
	}

	@Test
	@DisplayName("전체: 모든 분류의 문서와 회의록, 메모에서 찾는다. 회의록·메모만 골라 찾을 수도 있다")
	void ask_전체와_자동_포함() throws Exception {
		ZonedDateTime at = ZonedDateTime.of(2026, 3, 5, 14, 0, 0, 0, ZoneId.systemDefault());
		int meetingId = jdbc.queryForObject(
				"insert into meetings (title, started_at, status, minutes) values ('질답확인 주간 회의', ?, 'done', ?) returning id",
				Integer.class, java.sql.Timestamp.from(at.toInstant()), "## 결정 사항\n- 쿠폰환불 기간을 14일로 늘린다.");
		jdbc.update("insert into meetings (title, status, minutes) values ('질답확인 회의록 없는 회의', 'done', '  ')");
		int memoId = jdbc.queryForObject(
				"insert into memos (content) values ('<p>질답확인 메모 &amp; 쿠폰환불</p><p>쿠폰환불 담당은 <b>김민수</b></p>') returning id",
				Integer.class);
		jdbc.update("insert into memos (content) values ('<p> </p>')");
		reply = "정리했습니다.";

		JsonNode all = ask("*", "쿠폰환불", 200).get("messages").get(1).get("sources");

		assertThat(requests.get(0).user()).startsWith("[검색 범위] 전체 문서와 회의록, 메모\n");
		assertThat(all.valueStream().map(s -> s.get("title").asString())).contains("질답확인 환불 규정", "질답확인 다른 분류의 환불",
				"회의: 질답확인 주간 회의", "메모: 질답확인 메모 & 쿠폰환불");
		JsonNode meeting = all.valueStream().filter(s -> s.get("kind").asString().equals("meeting")).findFirst().orElseThrow();
		assertThat(meeting.get("refId").intValue()).isEqualTo(meetingId);
		assertThat(meeting.get("docId").intValue()).isZero();
		assertThat(meeting.get("label").asString()).isEqualTo("2026.3.5");
		assertThat(meeting.get("text").asString()).isEqualTo("## 결정 사항\n- 쿠폰환불 기간을 14일로 늘린다.");

		JsonNode meetings = ask("@meetings", "쿠폰환불", 200).get("messages").get(1).get("sources");
		assertThat(meetings.valueStream().map(s -> s.get("title").asString())).containsExactly("회의: 질답확인 주간 회의");
		assertThat(requests.get(1).user()).startsWith("[검색 범위] 회의록\n\n[자료]\n[1] 문서: 회의: 질답확인 주간 회의 (2026.3.5)\n");

		JsonNode memos = ask("@memos", "쿠폰환불 담당", 200).get("messages").get(1).get("sources");
		assertThat(memos).hasSize(1);
		assertThat(memos.get(0).get("kind").asString()).isEqualTo("memo");
		assertThat(memos.get(0).get("refId").intValue()).isEqualTo(memoId);
		assertThat(memos.get(0).get("text").asString()).isEqualTo("질답확인 메모 & 쿠폰환불\n쿠폰환불 담당은 김민수");
		// 분류마다 대화가 따로 남는다.
		assertThat(countMessages("*")).isEqualTo(2);
		assertThat(countMessages("@meetings")).isEqualTo(2);
		assertThat(countMessages("@memos")).isEqualTo(2);
		assertThat(countMessages(RULES)).isZero();
	}

	@Test
	@DisplayName("자동 포함의 수: 회의록이 있는 회의와 내용이 있는 메모만 센다")
	void builtins() throws Exception {
		JsonNode before = send(get("/api/rag/builtins"), 200);
		jdbc.update("insert into meetings (title, status, minutes) values ('질답확인 회의', 'done', '회의록')");
		jdbc.update("insert into meetings (title, status, minutes) values ('질답확인 빈 회의', 'done', ' ')");
		jdbc.update("insert into memos (content) values ('<p>메모</p>')");
		jdbc.update("insert into memos (content) values ('')");

		JsonNode after = send(get("/api/rag/builtins"), 200);

		assertThat(after.get("meetings").intValue() - before.get("meetings").intValue()).isEqualTo(1);
		assertThat(after.get("memos").intValue() - before.get("memos").intValue()).isEqualTo(1);
	}

	@Test
	@DisplayName("모델이 답하지 못하면 이유를 알리고 질문도 남기지 않는다")
	void ask_모델_오류() throws Exception {
		doThrow(new AiException("로컬 모델에 연결하지 못했습니다.")).when(ai).generate(any());

		JsonNode error = ask(RULES, "쿠폰환불은 며칠 안에 돼?", 400);

		assertThat(error.get("code").asString()).isEqualTo("ai_failed");
		assertThat(error.get("message").asString()).isEqualTo("로컬 모델에 연결하지 못했습니다.");
		assertThat(countMessages(RULES)).isZero();
	}

	@Test
	@DisplayName("도중에 멈추면 멈췄다고 알리고 질문도 남기지 않는다")
	void ask_멈춤() throws Exception {
		doThrow(new AiCancelledException()).when(ai).generate(any());

		JsonNode result = ask(RULES, "쿠폰환불은 며칠 안에 돼?", 200);

		assertThat(result.get("cancelled").booleanValue()).isTrue();
		assertThat(result.get("messages")).isEmpty();
		assertThat(countMessages(RULES)).isZero();
		send(post("/api/rag/cancel"), 204);
	}

	@Test
	@DisplayName("질문이 비어 있으면 거절한다")
	void ask_빈_질문() throws Exception {
		assertThat(ask(RULES, "  \n ", 400).get("message").asString()).isEqualTo("질문을 적어 주세요.");
		send(post("/api/rag/ask").contentType(MediaType.APPLICATION_JSON).content("{}"), 400);
		verify(ai, never()).generate(any());
	}

	@Test
	@DisplayName("대화 기록: 분류별로 읽고 지운다. 기존 앱이 남긴 기록도 읽는다")
	void messages() throws Exception {
		ask(RULES, "쿠폰환불은 며칠 안에 돼?", 200);
		ask(OTHER, "쿠폰환불 문의는 어디로 해?", 200);
		// 기존 앱의 처음 판이 남긴 기록에는 kind가 없다.
		jdbc.update("""
				insert into rag_messages (category, role, content, sources)
				values (?, 'assistant', '예전 답 [1]', '[{"n":1,"docId":5,"title":"예전 문서","label":"3쪽","text":"예전 대목"}]'::jsonb)""",
				OTHER);

		JsonNode other = send(get("/api/rag/messages").param("category", OTHER), 200);
		assertThat(other).hasSize(3);
		assertThat(other.get(2).get("content").asString()).isEqualTo("예전 답 [1]");
		assertThat(other.get(2).get("sources").get(0).get("label").asString()).isEqualTo("3쪽");
		assertThat(other.get(2).get("sources").get(0).has("kind")).isFalse();
		assertThat(other.get(2).get("createdAt").asString()).isNotBlank();

		send(delete("/api/rag/messages").param("category", OTHER), 204);

		assertThat(send(get("/api/rag/messages").param("category", OTHER), 200)).isEmpty();
		assertThat(send(get("/api/rag/messages").param("category", RULES), 200)).hasSize(2);
	}
}
