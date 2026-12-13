package io.github.kchmin.onebyone.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 첨부 파일 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 DB에 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class AttachmentApiTest {

	private static final String URL = "/api/attachments";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private AttachmentRepository attachments;

	@Autowired
	private AttachmentStorage storage;

	private final JsonMapper mapper = JsonMapper.builder().build();

	private int newTask() throws Exception {
		String body = mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"첨부 테스트\"}")).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return mapper.readTree(body).get("id").intValue();
	}

	private static MockMultipartFile file(String name, String text) {
		return new MockMultipartFile("files", name, "application/octet-stream", text.getBytes(StandardCharsets.UTF_8));
	}

	private JsonNode upload(int taskId, MockMultipartFile... files) throws Exception {
		var request = multipart(URL).param("kind", "task").param("id", String.valueOf(taskId));
		for (MockMultipartFile file : files) {
			request.file(file);
		}
		String body = mvc.perform(request).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return mapper.readTree(body);
	}

	private Path storedPath(int attachmentId) {
		return Path.of(attachments.findById(attachmentId).orElseThrow().getPath());
	}

	@Test
	@DisplayName("파일을 올리면 목록에 나오고 서버에 보관된다. 응답에는 서버 경로가 없다")
	void add_파일_둘_목록과_보관() throws Exception {
		int taskId = newTask();
		JsonNode list = upload(taskId, file("보고서.pdf", "PDF 내용"), file("메모.txt", "안녕"));

		assertThat(list).hasSize(2);
		assertThat(list.get(0).get("name").asString()).isEqualTo("보고서.pdf");
		assertThat(list.get(0).get("ownerKind").asString()).isEqualTo("task");
		assertThat(list.get(0).get("ownerId").intValue()).isEqualTo(taskId);
		assertThat(list.get(1).get("size").intValue()).isEqualTo("안녕".getBytes(StandardCharsets.UTF_8).length);
		assertThat(list.get(0).has("path")).isFalse();

		Path stored = storedPath(list.get(0).get("id").intValue());
		assertThat(storage.owns(stored)).isTrue();
		assertThat(stored.getFileName().toString()).endsWith(".pdf").doesNotContain("보고서");
		assertThat(Files.readString(stored)).isEqualTo("PDF 내용");

		mvc.perform(get(URL).param("kind", "task").param("id", String.valueOf(taskId)))
				.andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
	}

	@Test
	@DisplayName("같은 이름을 다시 올리면 번호가 붙는다")
	void add_같은_이름_번호가_붙는다() throws Exception {
		int taskId = newTask();
		upload(taskId, file("a.txt", "1"));
		JsonNode list = upload(taskId, file("a.txt", "2"), file("a.txt", "3"));

		assertThat(list.valueStream().map(node -> node.get("name").asString()).toList())
				.containsExactly("a.txt", "a (2).txt", "a (3).txt");
	}

	@Test
	@DisplayName("경로가 섞인 파일 이름을 올려도 보관 폴더 밖에 쓰지 않는다")
	void add_경로가_섞인_이름_보관_폴더_안에만() throws Exception {
		int taskId = newTask();
		JsonNode list = upload(taskId, file("..\\..\\..\\evil.txt", "x"));

		assertThat(list.get(0).get("name").asString()).isEqualTo("evil.txt");
		assertThat(storage.owns(storedPath(list.get(0).get("id").intValue()))).isTrue();
	}

	@Test
	@DisplayName("내려받으면 올린 내용과 이름이 그대로다")
	void file_내려받기_내용과_이름() throws Exception {
		int id = upload(newTask(), file("메모.txt", "안녕하세요")).get(0).get("id").intValue();

		mvc.perform(get(URL + "/" + id + "/file")).andExpect(status().isOk())
				.andExpect(header().string("Content-Disposition", containsString("attachment")))
				.andExpect(header().string("Content-Disposition", containsString("UTF-8''")))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(content().bytes("안녕하세요".getBytes(StandardCharsets.UTF_8)));
	}

	@Test
	@DisplayName("열기는 안전한 형식만 브라우저에서 보여 주고, 나머지는 내려받게 한다")
	void file_열기_안전한_형식만() throws Exception {
		int taskId = newTask();
		int text = upload(taskId, file("메모.txt", "안녕")).get(0).get("id").intValue();
		int html = upload(taskId, file("page.html", "<script>alert(1)</script>")).get(1).get("id").intValue();

		mvc.perform(get(URL + "/" + text + "/file").param("open", "true")).andExpect(status().isOk())
				.andExpect(header().string("Content-Disposition", containsString("inline")))
				.andExpect(content().contentType("text/plain;charset=UTF-8"));

		// UTF-8이 아닌 글 파일에는 글자 집합을 붙이지 않는다.
		MockMultipartFile cp949 = new MockMultipartFile("files", "옛글.txt", "text/plain",
				"안녕".getBytes(java.nio.charset.Charset.forName("MS949")));
		int old = upload(taskId, cp949).get(2).get("id").intValue();
		mvc.perform(get(URL + "/" + old + "/file").param("open", "true")).andExpect(status().isOk())
				.andExpect(content().contentType("text/plain"));

		mvc.perform(get(URL + "/" + html + "/file").param("open", "true")).andExpect(status().isOk())
				.andExpect(header().string("Content-Disposition", containsString("attachment")))
				.andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM));
	}

	@Test
	@DisplayName("첨부를 지우면 목록과 보관한 파일이 함께 없어진다")
	void delete_첨부_파일도_지워진다() throws Exception {
		int taskId = newTask();
		int id = upload(taskId, file("a.txt", "1")).get(0).get("id").intValue();
		Path stored = storedPath(id);

		mvc.perform(delete(URL + "/" + id)).andExpect(status().isNoContent());

		assertThat(Files.exists(stored)).isFalse();
		mvc.perform(get(URL).param("kind", "task").param("id", String.valueOf(taskId)))
				.andExpect(jsonPath("$", hasSize(0)));
		mvc.perform(get(URL + "/" + id + "/file")).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("기존 앱이 PC 경로로 저장한 첨부는 그 파일을 읽어 보내고, 지워도 파일은 남긴다")
	void 기존_경로_첨부_내려받기와_삭제(@TempDir Path legacyDir) throws Exception {
		int taskId = newTask();
		Path legacyFile = Files.writeString(legacyDir.resolve("옛 파일.txt"), "기존 앱의 파일");
		Attachment legacy = new Attachment();
		legacy.setOwnerKind("task");
		legacy.setOwnerId(taskId);
		legacy.setName("옛 파일.txt");
		legacy.setPath(legacyFile.toString());
		legacy.setSize(Files.size(legacyFile));
		int id = attachments.saveAndFlush(legacy).getId();

		mvc.perform(get(URL + "/" + id + "/file")).andExpect(status().isOk())
				.andExpect(content().bytes("기존 앱의 파일".getBytes(StandardCharsets.UTF_8)));

		mvc.perform(delete(URL + "/" + id)).andExpect(status().isNoContent());
		assertThat(attachments.findById(id)).isEmpty();
		assertThat(Files.exists(legacyFile)).isTrue();
	}

	@Test
	@DisplayName("파일이 없어진 첨부를 내려받으면 404다")
	void file_파일이_없으면_404() throws Exception {
		int id = upload(newTask(), file("a.txt", "1")).get(0).get("id").intValue();
		Files.delete(storedPath(id));

		mvc.perform(get(URL + "/" + id + "/file")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("not_found"));
	}

	@Test
	@DisplayName("할 일을 지우면 붙어 있던 파일도 함께 지워진다")
	void 할_일_삭제_첨부도_지워진다() throws Exception {
		int taskId = newTask();
		int id = upload(taskId, file("a.txt", "1")).get(0).get("id").intValue();
		Path stored = storedPath(id);

		mvc.perform(delete("/api/tasks/" + taskId)).andExpect(status().isNoContent());

		assertThat(attachments.findById(id)).isEmpty();
		assertThat(Files.exists(stored)).isFalse();
		assertThat(Files.exists(stored.getParent())).isFalse();
	}

	@Test
	@DisplayName("없는 할 일이나 잘못된 종류에는 붙일 수 없다")
	void add_없는_대상_거절() throws Exception {
		mvc.perform(multipart(URL).file(file("a.txt", "1")).param("kind", "task").param("id", "-1"))
				.andExpect(status().isNotFound());
		mvc.perform(multipart(URL).file(file("a.txt", "1")).param("kind", "memo").param("id", "1"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("bad_request"));
		mvc.perform(get(URL).param("kind", "memo").param("id", "1")).andExpect(status().isBadRequest());
	}
}
