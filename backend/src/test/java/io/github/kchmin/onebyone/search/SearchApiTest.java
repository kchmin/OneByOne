package io.github.kchmin.onebyone.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import java.util.List;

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

/** 검색 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class SearchApiTest {

	/** 다른 자료에는 없을 낱말 */
	private static final String WORD = "얼룩말검색어";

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

	private List<JsonNode> search(String query) throws Exception {
		return send(get("/api/search").param("q", query), null, 200).valueStream().toList();
	}

	private List<JsonNode> ofKind(List<JsonNode> results, String kind) {
		return results.stream().filter(r -> kind.equals(r.get("kind").asString())).toList();
	}

	@Test
	@DisplayName("찾을 말이 없으면 빈 목록")
	void search_빈_검색어() throws Exception {
		assertThat(search("")).isEmpty();
		assertThat(search("   ")).isEmpty();
		assertThat(send(get("/api/search"), null, 200)).isEmpty();
	}

	@Test
	@DisplayName("할 일은 제목, 메모, 담당자에서 찾고 끝낸 일은 뒤로 간다")
	void search_할_일() throws Exception {
		send(post("/api/tasks"), "{\"title\":\"끝낸 " + WORD + "\",\"status\":\"done\",\"dueDate\":\"2031-01-01\"}", 201);
		send(post("/api/tasks"),
				"{\"title\":\"메모에 있음\",\"notes\":\"<p>앞 글 <b>" + WORD + "</b> 뒤 글</p>\",\"dueDate\":\"2031-05-06\"}", 201);
		send(post("/api/tasks"), "{\"title\":\"담당자에 있음\",\"assignee\":\"" + WORD + "\",\"notes\":\"다른 내용\"}", 201);

		List<JsonNode> tasks = ofKind(search(WORD), "task");

		assertThat(tasks.stream().map(t -> t.get("title").asString()).toList()).containsExactly("메모에 있음", "담당자에 있음",
				"끝낸 " + WORD);
		assertThat(tasks.get(0).get("snippet").asString()).isEqualTo("앞 글 " + WORD + " 뒤 글");
		assertThat(tasks.get(0).get("date").asString()).isEqualTo("2031-05-06");
		assertThat(tasks.get(0).get("done").booleanValue()).isFalse();
		assertThat(tasks.get(1).get("snippet").asString()).isEqualTo("담당: " + WORD);
		assertThat(tasks.get(1).get("date").isNull()).isTrue();
		assertThat(tasks.get(2).get("done").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("서식 태그 안의 글자로는 찾지 않는다")
	void search_태그_안은_찾지_않는다() throws Exception {
		send(post("/api/tasks"), "{\"title\":\"색 있는 일\",\"notes\":\"<span style=\\\"color: #e5484d\\\">빨간 글</span>\"}", 201);
		send(post("/api/memos"), "{\"content\":\"<span style=\\\"color: #e5484d\\\">빨간 메모</span>\"}", 201);

		List<JsonNode> results = search("e5484d");

		assertThat(ofKind(results, "task")).isEmpty();
		assertThat(ofKind(results, "memo")).isEmpty();
	}

	@Test
	@DisplayName("일정, 메모, 데일리 스크럼에서 찾는다")
	void search_일정_메모_스크럼() throws Exception {
		send(post("/api/calendar-events"),
				"{\"title\":\"장소로 찾는 일정\",\"location\":\"" + WORD + " 회의실\",\"startsAt\":\"2031-02-03T01:00:00Z\"}", 201);
		send(post("/api/memos"), "{\"content\":\"<p>메모 첫 줄</p><p>" + WORD + " 이 들어 있다</p>\"}", 201);
		jdbc.update("delete from scrum_logs where log_date = '2031-03-09'");
		send(put("/api/scrum-logs"), "{\"date\":\"2031-03-09\",\"yesterday\":\"다른 것\",\"today\":\"- " + WORD + " 하기\"}", 200);

		List<JsonNode> results = search(WORD);

		JsonNode event = ofKind(results, "event").get(0);
		assertThat(event.get("title").asString()).isEqualTo("장소로 찾는 일정");
		assertThat(event.get("snippet").asString()).isEqualTo(WORD + " 회의실");
		assertThat(event.get("date").asString()).isEqualTo("2031-02-03T01:00:00Z");
		assertThat(event.has("done")).isFalse();
		JsonNode memo = ofKind(results, "memo").get(0);
		assertThat(memo.get("title").asString()).isEqualTo("메모 첫 줄 " + WORD + " 이 들어 있다");
		assertThat(memo.get("snippet").asString()).isEqualTo("메모 첫 줄 " + WORD + " 이 들어 있다");
		JsonNode scrum = ofKind(results, "scrum").get(0);
		assertThat(scrum.get("title").asString()).isEqualTo("데일리 스크럼");
		assertThat(scrum.get("snippet").asString()).isEqualTo("- " + WORD + " 하기");
		assertThat(scrum.get("date").asString()).isEqualTo("2031-03-09");
	}

	@Test
	@DisplayName("회의는 제목, 회의록, 발언, 참석자에서 찾고 어디서 찾았는지 알려 준다")
	void search_회의() throws Exception {
		Integer byTitle = meeting("제목에 " + WORD, "3층", "");
		Integer byMinutes = meeting("회의록 회의", "", "## 결정\n- " + WORD + " 을 쓰기로 했다");
		Integer bySegment = meeting("발언 회의", "", "");
		jdbc.update("insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, 1000, 2000, ?)", bySegment,
				"그건 " + WORD + " 때문입니다");
		Integer byAttendee = meeting("참석자 회의", "", "");
		Integer person = jdbc.queryForObject("insert into people (name) values (?) returning id", Integer.class, WORD);
		jdbc.update("insert into meeting_attendees (meeting_id, person_id) values (?, ?)", byAttendee, person);

		List<JsonNode> meetings = ofKind(search(WORD), "meeting");

		assertThat(snippetOf(meetings, byTitle)).isEqualTo("3층");
		assertThat(snippetOf(meetings, byMinutes)).isEqualTo("회의록: ## 결정 - " + WORD + " 을 쓰기로 했다");
		assertThat(snippetOf(meetings, bySegment)).isEqualTo("발언: 그건 " + WORD + " 때문입니다");
		assertThat(snippetOf(meetings, byAttendee)).isEqualTo("참석자: " + WORD);
	}

	@Test
	@DisplayName("%와 _는 글자 그대로 찾는다")
	void search_특수_문자() throws Exception {
		send(post("/api/tasks"), "{\"title\":\"진행률 100% " + WORD + "\"}", 201);
		send(post("/api/tasks"), "{\"title\":\"진행률 1000 " + WORD + "\"}", 201);

		assertThat(ofKind(search("100% " + WORD), "task")).hasSize(1);
		assertThat(ofKind(search("100_ " + WORD), "task")).isEmpty();
	}

	private Integer meeting(String title, String place, String minutes) {
		return jdbc.queryForObject(
				"insert into meetings (title, place, minutes, started_at) values (?, ?, ?, now()) returning id", Integer.class,
				title, place, minutes);
	}

	private String snippetOf(List<JsonNode> meetings, Integer id) {
		return meetings.stream().filter(m -> m.get("id").intValue() == id).findFirst().orElseThrow().get("snippet").asString();
	}
}
