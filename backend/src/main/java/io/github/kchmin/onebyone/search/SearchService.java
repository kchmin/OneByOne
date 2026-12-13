package io.github.kchmin.onebyone.search;

import static io.github.kchmin.onebyone.search.SearchText.has;
import static io.github.kchmin.onebyone.search.SearchText.snippet;
import static io.github.kchmin.onebyone.search.SearchText.stripTags;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회의, 할 일, 일정, 메모, 데일리 스크럼을 한 번에 찾는다. SQL과 규칙은 기존 앱의 search.ts와 같다. */
@Service
public class SearchService {

	/** 서식 태그를 뺀 글에서 찾도록 하는 SQL 조각 */
	private static final String PLAIN = "regexp_replace(%s, '<[^>]*>', ' ', 'g')";
	private static final int TITLE_LENGTH = 40;

	private final JdbcTemplate jdbc;

	public SearchService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public List<SearchResult> search(String rawQuery) {
		String query = rawQuery == null ? "" : rawQuery.strip();
		if (query.isEmpty()) {
			return List.of();
		}
		String like = SearchText.likePattern(query);
		List<SearchResult> results = new ArrayList<>();
		results.addAll(meetings(query, like));
		results.addAll(tasks(query, like));
		results.addAll(events(query, like));
		results.addAll(memos(query, like));
		results.addAll(scrumLogs(query, like));
		return results;
	}

	private List<SearchResult> meetings(String query, String like) {
		return jdbc.query(
				"""
						select m.id, m.title, m.place, m.minutes, m.started_at,
						       (select s.text from transcript_segments s where s.meeting_id = m.id and s.text ilike ? order by s.start_ms limit 1) as segment,
						       (select string_agg(p.name, ', ') from meeting_attendees a join people p on p.id = a.person_id where a.meeting_id = m.id) as attendees
						  from meetings m
						 where m.title ilike ? or m.place ilike ? or m.location ilike ? or m.minutes ilike ?
						    or exists (select 1 from transcript_segments s where s.meeting_id = m.id and s.text ilike ?)
						    or exists (select 1 from meeting_attendees a join people p on p.id = a.person_id where a.meeting_id = m.id and p.name ilike ?)
						 order by m.started_at desc limit 30
						""",
				(row, n) -> {
					String minutes = row.getString("minutes");
					String segment = row.getString("segment");
					String attendees = row.getString("attendees");
					String where = "";
					String text = row.getString("place");
					if (has(minutes, query)) {
						where = "회의록";
						text = minutes;
					} else if (segment != null && !segment.isEmpty()) {
						where = "발언";
						text = segment;
					} else if (has(attendees, query)) {
						where = "참석자";
						text = attendees;
					}
					String found = snippet(text, query);
					return new SearchResult("meeting", row.getInt("id"), row.getString("title"),
							where.isEmpty() ? found : where + ": " + found, row.getTimestamp("started_at").toInstant().toString(),
							null);
				}, like, like, like, like, like, like, like);
	}

	private List<SearchResult> tasks(String query, String like) {
		return jdbc.query("""
				select id, title, notes, assignee, status, due_date from tasks
				 where title ilike ? or %s ilike ? or assignee ilike ?
				 order by (status = 'done'), coalesce(due_date, '9999-12-31'), id desc limit 40
				""".formatted(PLAIN.formatted("notes")), (row, n) -> {
			String notes = row.getString("notes");
			String assignee = row.getString("assignee");
			String detail;
			if (has(notes, query)) {
				detail = snippet(notes, query);
			} else if (!assignee.isEmpty() && has(assignee, query)) {
				detail = "담당: " + assignee;
			} else {
				detail = SearchText.head(stripTags(notes));
			}
			// 날짜는 글자 그대로 읽는다. 시간대에 따라 값이 바뀌면 안 된다.
			return new SearchResult("task", row.getInt("id"), row.getString("title"), detail, row.getString("due_date"),
					"done".equals(row.getString("status")));
		}, like, like, like);
	}

	private List<SearchResult> events(String query, String like) {
		return jdbc.query("""
				select id, title, notes, location, starts_at from events
				 where title ilike ? or %s ilike ? or location ilike ?
				 order by starts_at desc limit 30
				""".formatted(PLAIN.formatted("notes")), (row, n) -> {
			String notes = row.getString("notes");
			return new SearchResult("event", row.getInt("id"), row.getString("title"),
					has(notes, query) ? snippet(notes, query) : row.getString("location"),
					row.getTimestamp("starts_at").toInstant().toString(), null);
		}, like, like, like);
	}

	private List<SearchResult> memos(String query, String like) {
		return jdbc.query("select id, content, updated_at from memos where %s ilike ? order by updated_at desc limit 30"
				.formatted(PLAIN.formatted("content")), (row, n) -> {
					String content = row.getString("content");
					String text = stripTags(content);
					String title = text.substring(0, Math.min(text.length(), TITLE_LENGTH));
					return new SearchResult("memo", row.getInt("id"), title.isEmpty() ? "(빈 메모)" : title,
							snippet(content, query), row.getTimestamp("updated_at").toInstant().toString(), null);
				}, like);
	}

	private List<SearchResult> scrumLogs(String query, String like) {
		return jdbc.query("""
				select id, log_date, yesterday, today, blockers from scrum_logs
				 where yesterday ilike ? or today ilike ? or blockers ilike ? order by log_date desc limit 20
				""", (row, n) -> {
			String text = Stream.of(row.getString("yesterday"), row.getString("today"), row.getString("blockers"))
					.filter(part -> has(part, query)).findFirst().orElse("");
			return new SearchResult("scrum", row.getInt("id"), "데일리 스크럼", snippet(text, query),
					row.getString("log_date"), null);
		}, like, like, like);
	}
}
