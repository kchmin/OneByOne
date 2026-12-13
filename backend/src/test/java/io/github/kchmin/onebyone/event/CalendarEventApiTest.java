package io.github.kchmin.onebyone.event;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import tools.jackson.databind.json.JsonMapper;

/** 일정 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class CalendarEventApiTest {

	private static final String URL = "/api/calendar-events";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	private final JsonMapper mapper = JsonMapper.builder().build();

	private ResultActions create(String json) throws Exception {
		return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private int createdId(String json) throws Exception {
		String body = create(json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return mapper.readTree(body).get("id").intValue();
	}

	private ResultActions update(int id, String json) throws Exception {
		return mvc.perform(patch(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	@DisplayName("아무것도 보내지 않으면 기본값으로 만들고, 시작 시각은 지금이다")
	void create_withoutBody_usesDefaults() throws Exception {
		create("{}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("새 일정"))
				.andExpect(jsonPath("$.notes").value(""))
				.andExpect(jsonPath("$.location").value(""))
				.andExpect(jsonPath("$.startsAt").value(notNullValue()))
				.andExpect(jsonPath("$.endsAt").value(nullValue()))
				.andExpect(jsonPath("$.allDay").value(false));
	}

	@Test
	@DisplayName("만든 일정은 그대로 돌아오고, 목록에 시작 시각 순으로 나온다")
	void create_thenList_isOrderedByStart() throws Exception {
		int later = createdId("""
				{"title":" 주간 회의 ","notes":"안건","location":"3층","startsAt":"2031-01-02T01:00:00.000Z",
				 "endsAt":"2031-01-02T02:00:00.000Z"}
				""");
		int earlier = createdId("{\"title\":\"휴가\",\"startsAt\":\"2031-01-01T15:00:00Z\",\"allDay\":true}");

		mvc.perform(get(URL)).andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.id == " + later + ")].title").value(hasItem("주간 회의")))
				.andExpect(jsonPath("$[?(@.id == " + later + ")].location").value(hasItem("3층")))
				.andExpect(jsonPath("$[?(@.id == " + later + ")].endsAt").value(hasItem("2031-01-02T02:00:00Z")))
				.andExpect(jsonPath("$[?(@.id == " + earlier + ")].allDay").value(hasItem(true)))
				.andExpect(jsonPath("$[-2].id").value(earlier))
				.andExpect(jsonPath("$[-1].id").value(later));
	}

	@Test
	@DisplayName("보낸 항목만 바뀌고, 끝 시각은 null로 보내면 비워진다")
	void update_changesOnlySentFields() throws Exception {
		int id = createdId(
				"{\"title\":\"원래\",\"location\":\"3층\",\"startsAt\":\"2031-01-02T01:00:00Z\",\"endsAt\":\"2031-01-02T02:00:00Z\"}");

		update(id, "{\"title\":\"  \",\"allDay\":true}").andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("제목 없음"))
				.andExpect(jsonPath("$.allDay").value(true))
				.andExpect(jsonPath("$.location").value("3층"))
				.andExpect(jsonPath("$.endsAt").value("2031-01-02T02:00:00Z"));

		update(id, "{\"endsAt\":null}").andExpect(status().isOk()).andExpect(jsonPath("$.endsAt").value(nullValue()));
	}

	@Test
	@DisplayName("지우면 목록에서 없어지고, 없는 것을 지워도 오류가 아니다")
	void delete_removesEvent() throws Exception {
		int id = createdId("{\"title\":\"지울 것\"}");

		mvc.perform(delete(URL + "/" + id)).andExpect(status().isNoContent());
		mvc.perform(delete(URL + "/" + id)).andExpect(status().isNoContent());

		mvc.perform(get(URL)).andExpect(jsonPath("$[*].id").value(not(hasItem(id))));
	}

	@Test
	@DisplayName("잘못된 값과 없는 대상은 공통 오류 형식으로 거절한다")
	void invalidInput_isRejected() throws Exception {
		int id = createdId("{}");

		create("{\"startsAt\":\"내일\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("bad_request"));
		update(id, "{\"startsAt\":null}").andExpect(status().isBadRequest());
		update(id, "{\"allDay\":\"yes\"}").andExpect(status().isBadRequest());
		update(2147483000, "{\"title\":\"x\"}").andExpect(status().isNotFound());
	}
}
