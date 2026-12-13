package io.github.kchmin.onebyone.scrum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/** 데일리 스크럼 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class ScrumLogApiTest {

	private static final String URL = "/api/scrum-logs";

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

	@Test
	@DisplayName("기록을 저장하면 날짜는 DB에 적은 그대로 들어간다")
	void save_새_기록() throws Exception {
		jdbc.update("delete from scrum_logs where log_date = '2031-03-05'");

		JsonNode saved = send(put(URL),
				"{\"date\":\"2031-03-05\",\"yesterday\":\"- 검색 API\",\"today\":\"- 검색 화면\\n- 테스트\",\"blockers\":\"\"}", 200);

		assertThat(saved.get("date").asString()).isEqualTo("2031-03-05");
		assertThat(saved.get("today").asString()).isEqualTo("- 검색 화면\n- 테스트");
		assertThat(jdbc.queryForObject("select log_date::text || '|' || yesterday from scrum_logs where id = ?", String.class,
				saved.get("id").intValue())).isEqualTo("2031-03-05|- 검색 API");
	}

	@Test
	@DisplayName("같은 날짜에 다시 저장하면 덮어쓰고, 보내지 않은 칸은 비운다")
	void save_같은_날짜는_덮어쓴다() throws Exception {
		jdbc.update("delete from scrum_logs where log_date = '2031-03-06'");
		int id = send(put(URL), "{\"date\":\"2031-03-06\",\"yesterday\":\"처음\",\"today\":\"처음\",\"blockers\":\"막힘\"}", 200)
				.get("id").intValue();

		JsonNode again = send(put(URL), "{\"date\":\"2031-03-06\",\"today\":\"다시\"}", 200);

		assertThat(again.get("id").intValue()).isEqualTo(id);
		assertThat(again.get("today").asString()).isEqualTo("다시");
		assertThat(again.get("yesterday").asString()).isEmpty();
		assertThat(again.get("blockers").asString()).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from scrum_logs where log_date = '2031-03-06'", Integer.class))
				.isEqualTo(1);
	}

	@Test
	@DisplayName("목록은 최근 날짜부터 나온다")
	void list_최근_날짜부터() throws Exception {
		jdbc.update("delete from scrum_logs");
		send(put(URL), "{\"date\":\"2031-03-01\",\"today\":\"a\"}", 200);
		send(put(URL), "{\"date\":\"2031-03-03\",\"today\":\"c\"}", 200);
		send(put(URL), "{\"date\":\"2031-03-02\",\"today\":\"b\"}", 200);

		JsonNode list = send(get(URL), null, 200);

		assertThat(list.valueStream().map(log -> log.get("date").asString()).toList()).containsExactly("2031-03-03",
				"2031-03-02", "2031-03-01");
	}

	@Test
	@DisplayName("날짜가 없거나 날짜가 아니면 거절한다")
	void save_날짜가_없으면_거절() throws Exception {
		send(put(URL), "{\"today\":\"날짜 없음\"}", 400);
		send(put(URL), "{\"date\":\"어제\",\"today\":\"x\"}", 400);
		send(put(URL), null, 400);
	}

	@Test
	@DisplayName("기록을 지운다. 없는 기록을 지워도 오류가 아니다")
	void delete_기록() throws Exception {
		jdbc.update("delete from scrum_logs where log_date = '2031-03-07'");
		int id = send(put(URL), "{\"date\":\"2031-03-07\",\"today\":\"지울 것\"}", 200).get("id").intValue();

		send(delete(URL + "/" + id), null, 204);

		assertThat(jdbc.queryForObject("select count(*) from scrum_logs where id = ?", Integer.class, id)).isZero();
		send(delete(URL + "/" + id), null, 204);
	}
}
