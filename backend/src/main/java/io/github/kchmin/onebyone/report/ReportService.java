package io.github.kchmin.onebyone.report;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.realtime.EventHub;

/** 업무 보고서. 기존 앱의 report.ts(buildReport, polishReport)를 옮겼다. 읽는 SQL도 기존 그대로다. */
@Service
public class ReportService {

	/** 다듬는 중인 글을 알린다. (기존 앱의 onReportProgress) */
	public static final String PROGRESS_EVENT = "reportProgress";
	/** 쓰는 중인 글을 화면에 알리는 간격 */
	private static final long EMIT_MS = 250;

	private static final String POLISH_PROMPT = """
			당신은 업무 보고서를 정리하는 담당자입니다.
			아래 [자료]는 업무 관리 프로그램에 기록된 사실입니다. 이 자료만으로 상급자에게 제출할 업무 보고서를 작성합니다.

			규칙:
			- 자료에 있는 내용만 쓰고, 없는 사실·수치·이름·날짜를 지어내지 않습니다.
			- 자료의 수치와 날짜는 바꾸지 않고 그대로 씁니다.
			- 간결한 한국어 보고서 문체로 쓰고, 표는 쓰지 않습니다.
			- 내용이 없는 항목은 "- 해당 없음"이라고 씁니다.
			- 아래 형식의 보고서 본문만 출력합니다.

			형식:
			# (자료의 제목 그대로)

			## 1. 주요 성과
			## 2. 진행 현황
			## 3. 회의 및 결정 사항
			## 4. 이슈 및 리스크
			## 5. 다음 계획""";

	private final JdbcTemplate jdbc;
	private final AiService ai;
	private final EventHub hub;

	public ReportService(JdbcTemplate jdbc, AiService ai, EventHub hub) {
		this.jdbc = jdbc;
		this.ai = ai;
		this.hub = hub;
	}

	/** 기간(from ~ to) 동안의 업무를 모아 보고서 초안을 만든다. 날짜의 앞뒤가 바뀌어 있으면 바로잡는다. */
	public String build(LocalDate from, LocalDate to, String title) {
		LocalDate start = from.isAfter(to) ? to : from;
		LocalDate end = from.isAfter(to) ? from : to;
		return ReportText.build(start, end, title, read(start, end), LocalDate.now(), ZoneId.systemDefault());
	}

	private ReportData read(LocalDate start, LocalDate end) {
		LocalDate next = end.plusDays(1);
		LocalDate nextEnd = end.plusDays(7);
		return new ReportData(
				jdbc.query("""
						select t.title, t.status, t.assignee, t.start_date, t.due_date, t.points, t.completed_at, s.name as sprint
						  from tasks t left join sprints s on s.id = t.sprint_id order by t.due_date nulls last, t.position
						""",
						(row, index) -> new ReportData.Task(row.getString("title"), row.getString("status"),
								row.getString("assignee"), row.getObject("start_date", LocalDate.class),
								row.getObject("due_date", LocalDate.class), (Integer) row.getObject("points"),
								instant(row.getTimestamp("completed_at")), row.getString("sprint"))),
				jdbc.query("""
						select m.title, m.place, m.started_at, m.minutes,
						       (select string_agg(p.name, ', ' order by a.position) from meeting_attendees a join people p on p.id = a.person_id where a.meeting_id = m.id) as attendees
						  from meetings m where m.started_at >= ?::date and m.started_at < (?::date + 1) order by m.started_at
						""",
						(row, index) -> new ReportData.Meeting(row.getString("title"), row.getString("place"),
								instant(row.getTimestamp("started_at")), row.getString("minutes"),
								row.getString("attendees")),
						start, end),
				jdbc.query("""
						select title, location, starts_at, ends_at, all_day from events
						 where starts_at < (?::date + 1) and coalesce(ends_at, starts_at) >= ?::date order by starts_at
						""",
						(row, index) -> new ReportData.Event(row.getString("title"), row.getString("location"),
								instant(row.getTimestamp("starts_at")), instant(row.getTimestamp("ends_at")),
								row.getBoolean("all_day")),
						end, start),
				jdbc.query("""
						select title, starts_at, all_day from events where starts_at >= ?::date and starts_at < (?::date + 1) order by starts_at
						""",
						(row, index) -> new ReportData.Event(row.getString("title"), "",
								instant(row.getTimestamp("starts_at")), null, row.getBoolean("all_day")),
						next, nextEnd),
				jdbc.query("""
						select s.name, s.goal, s.status, s.start_date, s.end_date,
						       coalesce(sum(coalesce(t.points, 1)), 0)::int as total,
						       coalesce(sum(coalesce(t.points, 1)) filter (where t.status = 'done'), 0)::int as burned,
						       count(t.id) filter (where t.status <> 'done')::int as left
						  from sprints s left join tasks t on t.sprint_id = s.id
						 where s.start_date <= ? and s.end_date >= ?
						 group by s.id order by s.start_date
						""",
						(row, index) -> new ReportData.Sprint(row.getString("name"), row.getString("goal"),
								row.getString("status"), row.getObject("start_date", LocalDate.class),
								row.getObject("end_date", LocalDate.class), row.getInt("total"), row.getInt("burned"),
								row.getInt("left")),
						end, start),
				jdbc.query("""
						select log_date, blockers from scrum_logs where log_date between ? and ? and btrim(blockers) <> '' order by log_date
						""",
						(row, index) -> new ReportData.Blocker(row.getObject("log_date", LocalDate.class),
								row.getString("blockers")),
						start, end));
	}

	private static Instant instant(Timestamp time) {
		return time == null ? null : time.toInstant();
	}

	/**
	 * 초안을 설정에서 고른 모델로 보고서 문체로 다듬는다. 다 쓸 때까지 기다린다.
	 * 쓰는 중인 글은 reportProgress 이벤트로 알린다.
	 */
	public String polish(String draft) {
		if (draft == null || draft.isBlank()) {
			throw new BadRequestException("다듬을 초안이 없습니다.");
		}
		long[] last = { 0 };
		String text = ai.generate(new GenerateRequest(POLISH_PROMPT, "[자료]\n" + draft, full -> {
			long now = System.currentTimeMillis();
			if (now - last[0] < EMIT_MS) {
				return;
			}
			last[0] = now;
			hub.publish(PROGRESS_EVENT, Map.of("text", full));
		}, null));
		return (text == null ? "" : text).replaceFirst("(?i)^```[a-z]*\\s*\\n", "").replaceFirst("\\n```\\s*$", "")
				.strip();
	}
}
