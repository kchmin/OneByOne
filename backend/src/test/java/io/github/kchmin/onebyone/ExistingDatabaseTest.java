package io.github.kchmin.onebyone;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.config.SchemaVersionCheck;
import io.github.kchmin.onebyone.task.Task;
import io.github.kchmin.onebyone.task.TaskRepository;

/**
 * 엔티티가 기존 DB의 테이블과 맞는지 확인한다.
 * 기존 DB에 붙으므로 읽기만 한다. 데이터를 바꾸는 테스트를 여기에 넣지 않는다.
 * DB 비밀번호(ONEBYONE_DB_PASSWORD)를 주었을 때만 돈다.
 */
@SpringBootTest
@Transactional(readOnly = true)
@EnabledIfEnvironmentVariable(named = "ONEBYONE_DB_PASSWORD", matches = ".+")
class ExistingDatabaseTest {

	/** 엔티티로 매핑한 테이블. 서버가 시작됐다는 것은 이 테이블들이 엔티티와 맞는다는 뜻이다(ddl-auto=validate). */
	private static final Map<String, String> TABLES = Map.ofEntries(
			Map.entry("people", "personRepository"),
			Map.entry("meetings", "meetingRepository"),
			Map.entry("meeting_attendees", "meetingAttendeeRepository"),
			Map.entry("transcript_segments", "transcriptSegmentRepository"),
			Map.entry("meeting_speakers", "meetingSpeakerRepository"),
			Map.entry("tasks", "taskRepository"),
			Map.entry("events", "calendarEventRepository"),
			Map.entry("memos", "memoRepository"),
			Map.entry("sprints", "sprintRepository"),
			Map.entry("scrum_logs", "scrumLogRepository"),
			Map.entry("work_orders", "workOrderRepository"),
			Map.entry("rag_docs", "ragDocRepository"),
			Map.entry("rag_chunks", "ragChunkRepository"),
			Map.entry("rag_messages", "ragMessageRepository"),
			Map.entry("attachments", "attachmentRepository"));

	@Autowired
	private ApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private SchemaVersionCheck schemaVersionCheck;

	@Autowired
	private TaskRepository tasks;

	@Test
	@DisplayName("스키마 버전이 엔티티가 기준으로 삼은 버전과 같다")
	void schemaVersion_matchesExpected() {
		assertThat(schemaVersionCheck.currentVersion()).isEqualTo(SchemaVersionCheck.EXPECTED);
	}

	@Test
	@DisplayName("schema_version을 뺀 모든 테이블이 엔티티로 매핑돼 있다")
	void everyTable_isMapped() {
		List<String> actual = jdbc.queryForList(
				"select table_name from information_schema.tables where table_schema = 'public' and table_name <> 'schema_version'",
				String.class);
		assertThat(actual).containsExactlyInAnyOrderElementsOf(TABLES.keySet());
	}

	@Test
	@DisplayName("모든 테이블의 기존 데이터가 엔티티로 읽힌다")
	void everyTable_readsExistingRows() {
		TABLES.forEach((table, beanName) -> {
			JpaRepository<?, ?> repository = context.getBean(beanName, JpaRepository.class);
			Long expected = jdbc.queryForObject("select count(*) from " + table, Long.class);
			assertThat(repository.count()).as("%s의 행 수", table).isEqualTo(expected);
			assertThat(repository.findAll(PageRequest.of(0, 50)).getContent())
					.as("%s의 데이터", table)
					.hasSize((int) Math.min(expected, 50));
		});
	}

	@Test
	@DisplayName("할 일의 꼬리표(text[])와 하위 할 일(jsonb)이 읽힌다")
	void task_readsArrayAndJson() {
		Integer withTags = jdbc.queryForObject("select count(*) from tasks where cardinality(tags) > 0", Integer.class);
		Integer withChecklist = jdbc.queryForObject("select count(*) from tasks where jsonb_array_length(checklist) > 0",
				Integer.class);
		List<Task> all = tasks.findAll();

		assertThat(all).allSatisfy(task -> {
			assertThat(task.getTags()).isNotNull();
			assertThat(task.getChecklist()).isNotNull();
		});
		assertThat(all.stream().filter(task -> task.getTags().length > 0)).hasSize(withTags);
		assertThat(all.stream().filter(task -> !task.getChecklist().isEmpty())).hasSize(withChecklist);
		all.stream().flatMap(task -> task.getChecklist().stream())
				.forEach(item -> assertThat(item.text()).isNotNull());
	}
}
