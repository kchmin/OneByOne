package io.github.kchmin.onebyone.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 메모 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class MemoApiTest {

	private static final String URL = "/api/memos";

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

	/** 자리 계산이 다른 메모지에 좌우되지 않게 비우고 시작한다 (테스트가 끝나면 되돌아간다). */
	@BeforeEach
	void emptyBoard() {
		jdbc.update("delete from memos");
	}

	private JsonNode send(MockHttpServletRequestBuilder request, String json, int expected) throws Exception {
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private JsonNode create(String json) throws Exception {
		return send(post(URL).param("columns", "3"), json, 201);
	}

	private JsonNode task(int id) throws Exception {
		entityManager.flush();
		entityManager.clear();
		return send(get("/api/tasks/" + id), null, 200);
	}

	@Test
	@DisplayName("메모지를 만들면 빈자리에 맨 위로 놓인다")
	void create_빈자리와_겹치는_순서() throws Exception {
		JsonNode first = create("{\"content\":\"첫 메모\",\"color\":\"pink\"}");
		JsonNode second = create(null);

		assertThat(first.get("content").asString()).isEqualTo("첫 메모");
		assertThat(first.get("color").asString()).isEqualTo("pink");
		assertThat(List.of(first.get("x").intValue(), first.get("y").intValue(), first.get("w").intValue(),
				first.get("h").intValue())).containsExactly(20, 20, 250, 250);
		assertThat(first.get("pinned").booleanValue()).isFalse();
		assertThat(first.get("taskId").isNull()).isTrue();
		assertThat(second.get("color").asString()).isEqualTo("yellow");
		assertThat(second.get("x").intValue()).isEqualTo(296);
		assertThat(second.get("z").intValue()).isEqualTo(first.get("z").intValue() + 1);

		JsonNode list = send(get(URL), null, 200);
		assertThat(list.valueStream().map(m -> m.get("id").intValue()).toList())
				.containsExactly(first.get("id").intValue(), second.get("id").intValue());
	}

	@Test
	@DisplayName("위치와 크기는 범위 안으로 맞추고, 맨 앞으로 가져올 수 있다")
	void update_위치_크기_맨_앞() throws Exception {
		int first = create("{\"content\":\"a\"}").get("id").intValue();
		int second = create("{\"content\":\"b\"}").get("id").intValue();

		JsonNode moved = send(patch(URL + "/" + first),
				"{\"x\":-50,\"y\":123.6,\"w\":50,\"h\":2000,\"pinned\":true,\"color\":\"blue\",\"front\":true}", 200);

		assertThat(List.of(moved.get("x").intValue(), moved.get("y").intValue(), moved.get("w").intValue(),
				moved.get("h").intValue())).containsExactly(0, 124, 160, 900);
		assertThat(moved.get("pinned").booleanValue()).isTrue();
		assertThat(moved.get("color").asString()).isEqualTo("blue");
		assertThat(moved.get("content").asString()).isEqualTo("a");
		JsonNode list = send(get(URL), null, 200);
		assertThat(list.valueStream().map(m -> m.get("id").intValue()).toList()).containsExactly(second, first);
	}

	@Test
	@DisplayName("없는 색이나 없는 메모지는 거절한다")
	void update_잘못된_요청() throws Exception {
		int id = create(null).get("id").intValue();
		send(patch(URL + "/" + id), "{\"color\":\"red\"}", 400);
		send(post(URL), "{\"color\":\"red\"}", 400);
		send(patch(URL + "/-1"), "{\"content\":\"x\"}", 404);
		send(post(URL + "/-1/to-task"), null, 404);
		send(post(URL + "/from-task/-1"), null, 404);
	}

	@Test
	@DisplayName("메모지를 할 일로 등록하면 첫 줄이 제목, 나머지가 메모가 되고 서로 연결된다")
	void toTask_첫_줄이_제목() throws Exception {
		int id = create("{\"content\":\"<p>장보기</p><p>우유, <b>계란</b></p>\"}").get("id").intValue();

		JsonNode memo = send(post(URL + "/" + id + "/to-task"), null, 200);

		int taskId = memo.get("taskId").intValue();
		assertThat(memo.get("taskStatus").asString()).isEqualTo("todo");
		JsonNode task = task(taskId);
		assertThat(task.get("title").asString()).isEqualTo("장보기");
		assertThat(task.get("notes").asString()).isEqualTo("<p>우유, <b>계란</b></p>");
		assertThat(task.get("memoId").intValue()).isEqualTo(id);
		// 다시 등록해도 할 일이 또 생기지 않는다.
		assertThat(send(post(URL + "/" + id + "/to-task"), null, 200).get("taskId").intValue()).isEqualTo(taskId);
	}

	@Test
	@DisplayName("내용이 없는 메모지는 할 일로 등록할 수 없다")
	void toTask_빈_메모() throws Exception {
		int id = create("{\"content\":\"<p><br></p>\"}").get("id").intValue();
		JsonNode error = send(post(URL + "/" + id + "/to-task"), null, 400);
		assertThat(error.get("message").asString()).isEqualTo("메모에 내용이 없습니다.");
	}

	@Test
	@DisplayName("연결된 메모지와 할 일은 한쪽을 고치면 다른 쪽이 따라간다")
	void 연결된_메모지와_할_일은_서로_따라간다() throws Exception {
		int id = create("{\"content\":\"처음 제목\"}").get("id").intValue();
		int taskId = send(post(URL + "/" + id + "/to-task"), null, 200).get("taskId").intValue();

		// 메모지 → 할 일
		send(patch(URL + "/" + id), "{\"content\":\"바꾼 제목<div>본문</div>\"}", 200);
		JsonNode task = task(taskId);
		assertThat(task.get("title").asString()).isEqualTo("바꾼 제목");
		assertThat(task.get("notes").asString()).isEqualTo("<div>본문</div>");

		// 내용을 비우면 제목은 "제목 없음"이 된다.
		send(patch(URL + "/" + id), "{\"content\":\"\"}", 200);
		assertThat(task(taskId).get("title").asString()).isEqualTo("제목 없음");

		// 할 일 → 메모지, 완료 표시도 따라온다.
		send(patch("/api/tasks/" + taskId), "{\"title\":\"할 일에서 고침\",\"notes\":\"메모\",\"status\":\"done\"}", 200);
		entityManager.flush();
		entityManager.clear();
		JsonNode memo = send(get(URL), null, 200).get(0);
		assertThat(memo.get("content").asString()).isEqualTo("할 일에서 고침<div>메모</div>");
		assertThat(memo.get("taskStatus").asString()).isEqualTo("done");
	}

	@Test
	@DisplayName("할 일을 메모지로 붙이면 제목과 메모가 합쳐지고, 두 번 붙여도 하나다")
	void fromTask_할_일을_메모지로() throws Exception {
		int taskId = send(post("/api/tasks"), "{\"title\":\"보고서 <초안>\",\"notes\":\"월요일까지\"}", 201).get("id").intValue();

		JsonNode memo = send(post(URL + "/from-task/" + taskId).param("columns", "3"), null, 200);

		assertThat(memo.get("content").asString()).isEqualTo("보고서 &lt;초안&gt;<div>월요일까지</div>");
		assertThat(memo.get("color").asString()).isEqualTo("yellow");
		assertThat(memo.get("taskId").intValue()).isEqualTo(taskId);
		assertThat(send(post(URL + "/from-task/" + taskId), null, 200).get("id").intValue())
				.isEqualTo(memo.get("id").intValue());
		assertThat(send(get(URL), null, 200)).hasSize(1);
	}

	@Test
	@DisplayName("메모지를 지워도 할 일은 남고, 할 일을 지워도 메모지는 남는다")
	void delete_연결만_풀린다() throws Exception {
		int id = create("{\"content\":\"남을 할 일\"}").get("id").intValue();
		int taskId = send(post(URL + "/" + id + "/to-task"), null, 200).get("taskId").intValue();
		send(delete(URL + "/" + id), null, 204);
		assertThat(task(taskId).get("memoId").isNull()).isTrue();

		int other = send(post(URL + "/from-task/" + taskId), null, 200).get("id").intValue();
		send(delete("/api/tasks/" + taskId), null, 204);
		entityManager.flush();
		entityManager.clear();
		JsonNode memo = send(get(URL), null, 200).get(0);
		assertThat(memo.get("id").intValue()).isEqualTo(other);
		assertThat(memo.get("taskId").isNull()).isTrue();
		send(delete(URL + "/" + other), null, 204);
		send(delete(URL + "/" + other), null, 204);
	}

	@Test
	@DisplayName("정리하면 고정한 메모지부터 줄 맞춰 놓인다")
	void tidy_줄_맞추기() throws Exception {
		int a = create("{\"content\":\"a\"}").get("id").intValue();
		int b = create("{\"content\":\"b\"}").get("id").intValue();
		int c = create("{\"content\":\"c\"}").get("id").intValue();
		send(patch(URL + "/" + a), "{\"x\":600,\"y\":500}", 200);
		send(patch(URL + "/" + c), "{\"x\":900,\"y\":900,\"pinned\":true}", 200);

		JsonNode list = send(post(URL + "/tidy").param("boardWidth", "600"), null, 200);

		assertThat(list.valueStream()
				.map(m -> m.get("id").intValue() + "@" + m.get("x").intValue() + "," + m.get("y").intValue() + " z"
						+ m.get("z").intValue())
				.toList()).containsExactly(c + "@20,20 z1", b + "@296,20 z2", a + "@20,296 z3");
	}
}
