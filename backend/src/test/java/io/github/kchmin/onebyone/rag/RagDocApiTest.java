package io.github.kchmin.onebyone.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 문서 Q&A의 문서 등록을 테스트용 DB에서 확인한다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class RagDocApiTest {

	private static final String URL = "/api/rag/docs";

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

	private JsonNode send(RequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private JsonNode addText(String title, String text, String category) throws Exception {
		return send(post(URL + "/text").contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(Map.of("title", title, "text", text, "category", category))), 201);
	}

	private static MockMultipartFile file(String name, byte[] content) {
		return new MockMultipartFile("files", name, "application/octet-stream", content);
	}

	private List<String> chunksOf(int docId) {
		return jdbc.queryForList("select text from rag_chunks where doc_id = ? order by seq", String.class, docId);
	}

	@Test
	@DisplayName("파일 등록: 읽은 파일은 대목으로 나눠 등록하고, 읽지 못한 파일은 이유를 돌려준다")
	void addFiles() throws Exception {
		byte[] docx = DocTextTest.zip(Map.of("word/document.xml",
				"<w:p><w:r><w:t>출장비는 영수증을 붙여 청구한다.</w:t></w:r></w:p><w:p><w:r><w:t>숙박비는 1박 10만 원까지.</w:t></w:r></w:p>"));
		byte[] pdf = DocTextTest.pdf("Refund within 7 days", "Receipt required");

		JsonNode result = send(multipart(URL + "/files").file(file("출장 규정.docx", docx))
				.file(file("C:\\Users\\someone\\문서\\policy.pdf", pdf)).file(file("옛 문서.hwp", new byte[] { 1 }))
				.file(file("빈 파일.txt", "   ".getBytes(StandardCharsets.UTF_8))).param("category", "  인사 규정  "), 200);

		assertThat(result.get("added")).hasSize(2);
		JsonNode word = result.get("added").get(0);
		assertThat(word.get("title").asString()).isEqualTo("출장 규정.docx");
		assertThat(word.get("category").asString()).isEqualTo("인사 규정");
		assertThat(word.get("sourceName").asString()).isEqualTo("출장 규정.docx");
		assertThat(word.get("chunks").intValue()).isEqualTo(1);
		String text = "출장비는 영수증을 붙여 청구한다.\n숙박비는 1박 10만 원까지.";
		assertThat(word.get("chars").intValue()).isEqualTo(text.length());
		assertThat(chunksOf(word.get("id").intValue())).containsExactly(text);
		// 경로가 붙어 온 이름은 파일 이름만 쓴다. PDF는 쪽마다 대목이 되고 쪽 번호가 붙는다.
		JsonNode policy = result.get("added").get(1);
		assertThat(policy.get("title").asString()).isEqualTo("policy.pdf");
		assertThat(jdbc.queryForList("select label || ':' || text from rag_chunks where doc_id = ? order by seq",
				String.class, policy.get("id").intValue())).containsExactly("1쪽:Refund within 7 days", "2쪽:Receipt required");
		assertThat(jdbc.queryForObject("select source_path from rag_docs where id = ?", String.class,
				policy.get("id").intValue())).isEqualTo("policy.pdf");
		assertThat(result.get("failed")).hasSize(2);
		assertThat(result.get("failed").get(0).get("file").asString()).isEqualTo("옛 문서.hwp");
		assertThat(result.get("failed").get(0).get("error").asString()).startsWith("예전 한글 형식(.hwp)은 읽지 못합니다.");
		assertThat(result.get("failed").get(1).get("error").asString())
				.isEqualTo("문서에서 글자를 찾지 못했습니다. 스캔한 이미지로만 된 문서는 읽지 못합니다.");
		verify(hub, times(1)).publish(eq("ragDocsChanged"), any());
		// 목록의 맨 위에 나온다 (같은 때에 등록한 것은 나중 것이 위).
		JsonNode listed = send(get(URL), 200);
		assertThat(listed.get(0).get("id").intValue()).isEqualTo(policy.get("id").intValue());
		assertThat(listed.get(1).get("id").intValue()).isEqualTo(word.get("id").intValue());
	}

	@Test
	@DisplayName("파일 등록: 모두 읽지 못하면 아무것도 등록하지 않고 알리지도 않는다")
	void addFiles_모두_실패() throws Exception {
		int before = jdbc.queryForObject("select count(*) from rag_docs", Integer.class);

		JsonNode result = send(multipart(URL + "/files").file(file("사진.png", new byte[] { 1, 2 })), 200);

		assertThat(result.get("added")).isEmpty();
		assertThat(result.get("failed")).hasSize(1);
		assertThat(jdbc.queryForObject("select count(*) from rag_docs", Integer.class)).isEqualTo(before);
		verify(hub, never()).publish(eq("ragDocsChanged"), any());
	}

	@Test
	@DisplayName("긴 문서는 여러 대목으로 나뉘고, 글자 수는 대목 글자 수의 합이다")
	void addText_긴_글() throws Exception {
		String text = ("환불 규정 문장입니다. ".repeat(60) + "\n").repeat(4);

		JsonNode doc = addText("환불 규정", text, "규정");

		List<String> chunks = chunksOf(doc.get("id").intValue());
		assertThat(chunks).hasSizeGreaterThan(2).isEqualTo(Chunker.chunk(text));
		assertThat(doc.get("chunks").intValue()).isEqualTo(chunks.size());
		assertThat(doc.get("chars").intValue()).isEqualTo(chunks.stream().mapToInt(String::length).sum());
		assertThat(jdbc.queryForList("select seq from rag_chunks where doc_id = ? order by seq", Integer.class,
				doc.get("id").intValue())).first().isEqualTo(0);
	}

	@Test
	@DisplayName("글로 등록: 제목을 비우면 첫 줄 40자를 쓰고, 내용이 없으면 거절한다")
	void addText() throws Exception {
		JsonNode doc = addText("  ", "\n\n와이파이 비밀번호는 안내 데스크에서 확인할 수 있고 손님용은 따로 있습니다 그리고 더 긴 설명\n둘째 줄", "");

		assertThat(doc.get("title").asString()).isEqualTo("와이파이 비밀번호는 안내 데스크에서 확인할 수 있고 손님용은 따로 있습니다 그리고 더 긴 설명".substring(0, 40));
		assertThat(doc.get("category").asString()).isEmpty();
		assertThat(doc.get("sourceName").asString()).isEmpty();
		assertThat(addText(" 직접 정한 제목 ", "내용", " 메모 ").get("title").asString()).isEqualTo("직접 정한 제목");

		JsonNode error = send(post(URL + "/text").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"제목\",\"text\":\"  \\n \"}"), 400);
		assertThat(error.get("message").asString()).isEqualTo("내용을 적어 주세요.");
		send(post(URL + "/text").contentType(MediaType.APPLICATION_JSON).content("{}"), 400);
	}

	@Test
	@DisplayName("고치기: 제목과 분류를 바꾼다. 제목을 비우면 그대로 두고, 분류를 비우면 미분류가 된다")
	void update() throws Exception {
		int id = addText("처음 제목", "내용", "처음 분류").get("id").intValue();

		JsonNode renamed = send(patch(URL + "/" + id).contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\" 새 제목 \",\"category\":\" 새 분류 \"}"), 200);
		assertThat(renamed.get("title").asString()).isEqualTo("새 제목");
		assertThat(renamed.get("category").asString()).isEqualTo("새 분류");

		JsonNode kept = send(patch(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"  \"}"), 200);
		assertThat(kept.get("title").asString()).isEqualTo("새 제목");
		assertThat(kept.get("category").asString()).isEqualTo("새 분류");

		JsonNode cleared = send(patch(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"\"}"),
				200);
		assertThat(cleared.get("category").asString()).isEmpty();
		assertThat(jdbc.queryForObject("select title || '|' || category from rag_docs where id = ?", String.class, id))
				.isEqualTo("새 제목|");
		// 대목은 그대로다.
		assertThat(chunksOf(id)).containsExactly("내용");
		send(patch(URL + "/2147483647").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"가\"}"), 404);
	}

	@Test
	@DisplayName("삭제: 문서와 대목이 함께 지워진다")
	void remove() throws Exception {
		int id = addText("지울 문서", "내용", "").get("id").intValue();

		send(delete(URL + "/" + id), 204);

		assertThat(jdbc.queryForObject("select count(*) from rag_docs where id = ?", Integer.class, id)).isZero();
		assertThat(chunksOf(id)).isEmpty();
		send(delete(URL + "/" + id), 404);
	}

	@Test
	@DisplayName("분류 목록: 분류마다 문서 수를 센다")
	void categories() throws Exception {
		addText("가", "내용", "확인용 분류 가");
		addText("나", "내용", "확인용 분류 가");
		addText("다", "내용", "확인용 분류 나");

		JsonNode categories = send(get("/api/rag/categories"), 200);

		assertThat(categories.valueStream().filter(c -> c.get("name").asString().startsWith("확인용 분류"))
				.map(c -> c.get("name").asString() + ":" + c.get("docs").intValue()))
				.containsExactly("확인용 분류 가:2", "확인용 분류 나:1");
	}

	@Test
	@DisplayName("기존 앱이 등록한 문서: 그대로 보이고, PC 안의 경로는 보내지 않고 파일 이름만 보낸다")
	void 기존_문서() throws Exception {
		int id = jdbc.queryForObject("""
				insert into rag_docs (title, category, source_path, chars)
				values ('규정.pdf', '인사 규정', 'C:\\Users\\someone\\문서\\규정.pdf', 12) returning id""", Integer.class);
		jdbc.update("insert into rag_chunks (doc_id, seq, label, text) values (?, 0, '1쪽', '환불은 7일 이내')", id);

		String body = mvc.perform(get(URL)).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);

		assertThat(body).doesNotContain("someone");
		JsonNode doc = mapper.readTree(body).valueStream().filter(d -> d.get("id").intValue() == id).findFirst()
				.orElseThrow();
		assertThat(doc.get("sourceName").asString()).isEqualTo("규정.pdf");
		assertThat(doc.get("chunks").intValue()).isEqualTo(1);
		assertThat(doc.get("chars").intValue()).isEqualTo(12);
		assertThat(doc.get("createdAt").asString()).isNotBlank();
	}
}
