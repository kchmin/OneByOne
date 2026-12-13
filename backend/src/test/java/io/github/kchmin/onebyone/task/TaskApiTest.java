package io.github.kchmin.onebyone.task;

import static org.assertj.core.api.Assertions.assertThat;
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
import io.github.kchmin.onebyone.memo.Memo;
import io.github.kchmin.onebyone.memo.MemoRepository;
import io.github.kchmin.onebyone.scrum.Sprint;
import io.github.kchmin.onebyone.scrum.SprintRepository;
import tools.jackson.databind.json.JsonMapper;

/** 할 일 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class TaskApiTest {

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbc;

	@Autowired
	private jakarta.persistence.EntityManager entityManager;

	@Autowired
	private TaskRepository tasks;

	@Autowired
	private MemoRepository memos;

	@Autowired
	private SprintRepository sprints;

	private final JsonMapper mapper = JsonMapper.builder().build();

	private ResultActions create(String json) throws Exception {
		return mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private int createdId(String json) throws Exception {
		String body = create(json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return mapper.readTree(body).get("id").intValue();
	}

	private ResultActions update(int id, String json) throws Exception {
		return mvc.perform(patch("/api/tasks/" + id).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	@DisplayName("아무것도 보내지 않으면 기본값으로 만들고, 순서는 맨 뒤다")
	void create_withoutBody_usesDefaults() throws Exception {
		double last = tasks.maxPosition();

		create("{}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(notNullValue()))
				.andExpect(jsonPath("$.title").value("새 할 일"))
				.andExpect(jsonPath("$.notes").value(""))
				.andExpect(jsonPath("$.status").value("todo"))
				.andExpect(jsonPath("$.priority").value(0))
				.andExpect(jsonPath("$.position").value(last + 1))
				.andExpect(jsonPath("$.tags.length()").value(0))
				.andExpect(jsonPath("$.checklist.length()").value(0))
				.andExpect(jsonPath("$.dueDate").value(nullValue()))
				.andExpect(jsonPath("$.completedAt").value(nullValue()))
				.andExpect(jsonPath("$.createdAt").value(notNullValue()));
	}

	@Test
	@DisplayName("모든 항목을 넣어 만들면 그대로 돌아오고, 목록에도 나온다")
	void create_withAllFields_roundTrips() throws Exception {
		Sprint sprint = new Sprint();
		sprint.setName("테스트 스프린트");
		sprint.setStartDate(java.time.LocalDate.parse("2026-12-14"));
		sprint.setEndDate(java.time.LocalDate.parse("2026-12-27"));
		Integer sprintId = sprints.saveAndFlush(sprint).getId();

		int id = createdId("""
				{"title":"  보고서 쓰기  ","notes":"<b>초안</b>","status":"doing","priority":1,
				 "startDate":"2026-12-14","dueDate":"2026-12-18","startTime":"09:30","endTime":"11:00",
				 "remindAt":"2026-12-14T00:00:00.000Z","assignee":"김민","sprintId":%d,"points":3,
				 "tags":["#고객사", "고객사", " 내부 ", ""],
				 "checklist":[{"text":" 자료 모으기 ","done":true},{"text":"","done":false},{"text":"검토"}]}
				""".formatted(sprintId));

		mvc.perform(get("/api/tasks/" + id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("보고서 쓰기"))
				.andExpect(jsonPath("$.notes").value("<b>초안</b>"))
				.andExpect(jsonPath("$.status").value("doing"))
				.andExpect(jsonPath("$.priority").value(1))
				.andExpect(jsonPath("$.startDate").value("2026-12-14"))
				.andExpect(jsonPath("$.dueDate").value("2026-12-18"))
				.andExpect(jsonPath("$.startTime").value("09:30"))
				.andExpect(jsonPath("$.endTime").value("11:00"))
				.andExpect(jsonPath("$.remindAt").value("2026-12-14T00:00:00Z"))
				.andExpect(jsonPath("$.assignee").value("김민"))
				.andExpect(jsonPath("$.sprintId").value(sprintId))
				.andExpect(jsonPath("$.points").value(3))
				.andExpect(jsonPath("$.tags.length()").value(2))
				.andExpect(jsonPath("$.tags[0]").value("고객사"))
				.andExpect(jsonPath("$.tags[1]").value("내부"))
				.andExpect(jsonPath("$.checklist.length()").value(2))
				.andExpect(jsonPath("$.checklist[0].text").value("자료 모으기"))
				.andExpect(jsonPath("$.checklist[0].done").value(true))
				.andExpect(jsonPath("$.checklist[1].done").value(false));

		mvc.perform(get("/api/tasks")).andExpect(status().isOk()).andExpect(jsonPath("$[*].id").value(hasItem(id)));
	}

	@Test
	@DisplayName("보낸 항목만 바뀌고, null로 보낸 항목은 비워진다")
	void update_changesOnlySentFields() throws Exception {
		int id = createdId("{\"title\":\"원래\",\"dueDate\":\"2026-12-18\",\"assignee\":\"김민\",\"tags\":[\"a\"]}");

		update(id, "{\"title\":\"바뀜\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("바뀜"))
				.andExpect(jsonPath("$.dueDate").value("2026-12-18"))
				.andExpect(jsonPath("$.assignee").value("김민"))
				.andExpect(jsonPath("$.tags[0]").value("a"));

		update(id, "{\"dueDate\":null,\"title\":\"  \"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.dueDate").value(nullValue()))
				.andExpect(jsonPath("$.title").value("제목 없음"));

		update(id, "{\"dueDate\":\"\"}").andExpect(status().isOk()).andExpect(jsonPath("$.dueDate").value(nullValue()));
	}

	@Test
	@DisplayName("완료로 바꾸면 완료 시각이 남고, 되돌리면 지워진다")
	void update_status_setsCompletedAt() throws Exception {
		int id = createdId("{\"title\":\"일\"}");

		update(id, "{\"status\":\"done\"}").andExpect(jsonPath("$.completedAt").value(notNullValue()));
		Object first = tasks.findById(id).orElseThrow().getCompletedAt();
		update(id, "{\"status\":\"done\"}");
		assertThat(tasks.findById(id).orElseThrow().getCompletedAt()).isEqualTo(first);

		update(id, "{\"status\":\"doing\"}").andExpect(jsonPath("$.completedAt").value(nullValue()));
		create("{\"status\":\"done\"}").andExpect(jsonPath("$.completedAt").value(notNullValue()));
	}

	@Test
	@DisplayName("알림 시각을 바꾸면 다시 울리게 하고, 그대로면 건드리지 않는다")
	void update_remindAt_resetsRemindedOnlyWhenChanged() throws Exception {
		int id = createdId("{\"remindAt\":\"2026-12-14T00:00:00Z\"}");
		Task task = tasks.findById(id).orElseThrow();
		task.setRemindedAt(java.time.Instant.parse("2026-12-14T00:00:05Z"));
		tasks.saveAndFlush(task);

		update(id, "{\"remindAt\":\"2026-12-14T00:00:00.000Z\"}").andExpect(status().isOk());
		assertThat(tasks.findById(id).orElseThrow().getRemindedAt()).isNotNull();

		update(id, "{\"remindAt\":\"2026-12-15T00:00:00Z\"}").andExpect(status().isOk());
		assertThat(tasks.findById(id).orElseThrow().getRemindedAt()).isNull();
	}

	@Test
	@DisplayName("메모지와 연결된 할 일은 제목이나 메모를 고치면 메모지 내용도 따라 바뀐다")
	void update_titleOrNotes_syncsLinkedMemo() throws Exception {
		int id = createdId("{\"title\":\"제목\"}");
		Memo memo = new Memo();
		memo.setContent("제목");
		memo.setTaskId(id);
		Integer memoId = memos.saveAndFlush(memo).getId();

		update(id, "{\"title\":\"a<b\",\"notes\":\"첫 줄\\n둘째 줄\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.memoId").value(memoId));

		assertThat(memos.findById(memoId).orElseThrow().getContent()).isEqualTo("a&lt;b<div>첫 줄<br>둘째 줄</div>");
	}

	@Test
	@DisplayName("지우면 목록에서 없어지고, 없는 것을 지워도 오류가 아니다")
	void delete_removesTask() throws Exception {
		int id = createdId("{\"title\":\"지울 것\"}");

		mvc.perform(delete("/api/tasks/" + id)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/tasks/" + id)).andExpect(status().isNoContent());

		mvc.perform(get("/api/tasks")).andExpect(jsonPath("$[*].id").value(not(hasItem(id))));
		mvc.perform(get("/api/tasks/" + id)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("not_found"));
	}

	@Test
	@DisplayName("잘못된 값과 없는 대상은 공통 오류 형식으로 거절한다")
	void invalidInput_isRejected() throws Exception {
		int id = createdId("{}");

		create("{\"status\":\"later\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("bad_request"));
		create("{\"dueDate\":\"12/18\"}").andExpect(status().isBadRequest());
		create("{\"sprintId\":2147483000}").andExpect(status().isBadRequest());
		update(id, "{\"tags\":\"a\"}").andExpect(status().isBadRequest());
		update(id, "{\"priority\":null}").andExpect(status().isBadRequest());
		update(id, "{\"points\":-1}").andExpect(status().isBadRequest());
		// 중요도 -1(낮음, 녹색)은 올바른 값이다.
		update(id, "{\"priority\":-1}").andExpect(status().isOk()).andExpect(jsonPath("$.priority").value(-1));
		update(2147483000, "{\"title\":\"x\"}").andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("날짜와 시각은 DB에 적힌 글자 그대로 저장되고 읽힌다 (시간대에 따라 바뀌지 않는다)")
	void dateAndTime_storedAsWritten() throws Exception {
		int id = createdId("{\"title\":\"시각\",\"startDate\":\"2026-12-30\",\"dueDate\":\"2026-12-31\","
				+ "\"startTime\":\"14:00\",\"endTime\":\"23:30\",\"remindAt\":\"2026-12-31T05:00:00Z\"}");
		entityManager.flush();

		// 기존 앱과 같은 값이 DB에 들어가야 한다.
		java.util.Map<String, Object> row = jdbc.queryForMap("select start_date::text as start_date, due_date::text as due_date, "
				+ "start_time::text as start_time, end_time::text as end_time, "
				+ "(remind_at at time zone 'UTC')::text as remind_at from tasks where id = ?", id);
		org.assertj.core.api.Assertions.assertThat(row).containsEntry("start_date", "2026-12-30").containsEntry("due_date", "2026-12-31")
				.containsEntry("start_time", "14:00:00").containsEntry("end_time", "23:30:00")
				.containsEntry("remind_at", "2026-12-31 05:00:00");

		// 기존 앱이 적어 둔 값도 그대로 읽혀야 한다.
		jdbc.update("update tasks set start_time = '09:15', end_time = '00:30', due_date = '2027-01-01', "
				+ "remind_at = '2027-01-01 09:00:00+09' where id = ?", id);
		entityManager.clear();
		mvc.perform(get("/api/tasks/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.startTime").value("09:15"))
				.andExpect(jsonPath("$.endTime").value("00:30")).andExpect(jsonPath("$.dueDate").value("2027-01-01"))
				.andExpect(jsonPath("$.remindAt").value("2027-01-01T00:00:00Z"));
	}
}
