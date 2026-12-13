package io.github.kchmin.onebyone.meeting;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 회의를 읽는 SQL. 기존 앱의 db.ts에 있던 문장을 그대로 옮겼다. */
@Repository
public class MeetingReader {

	private static final String SUMMARY_SELECT = """
			select m.*, (select count(*) from meeting_attendees a where a.meeting_id = m.id) as attendee_count
			  from meetings m
			""";

	private final JdbcTemplate jdbc;

	public MeetingReader(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** 최근 회의부터 500건 */
	public List<MeetingSummaryResponse> list() {
		return jdbc.query(SUMMARY_SELECT + " order by m.started_at desc, m.id desc limit 500", MeetingReader::summary);
	}

	/** 제목, 장소, 위치, 회의록, 참석자, 발언에서 찾는다. */
	public List<MeetingSummaryResponse> search(String like) {
		return jdbc.query(SUMMARY_SELECT + """
				 where m.title ilike ? or m.place ilike ? or m.location ilike ? or m.minutes ilike ?
				    or exists (select 1 from meeting_attendees a join people p on p.id = a.person_id
				               where a.meeting_id = m.id and p.name ilike ?)
				    or exists (select 1 from transcript_segments s where s.meeting_id = m.id and s.text ilike ?)
				 order by m.started_at desc, m.id desc limit 500
				""", MeetingReader::summary, like, like, like, like, like, like);
	}

	public Optional<MeetingResponse> find(Integer id) {
		return jdbc.query(SUMMARY_SELECT + " where m.id = ?", (row, n) -> {
			MeetingSummaryResponse s = summary(row, n);
			return new MeetingResponse(s.id(), s.title(), s.place(), s.location(), s.startedAt(), s.endedAt(), s.status(),
					s.hasAudio(), s.attendeeCount(), attendees(id), (Integer) row.getObject("audio_duration_ms"),
					row.getString("minutes"), segments(id), speakerNames(id), row.getString("followup_mail"));
		}, id).stream().findFirst();
	}

	/** 참석자 이름 (적은 순서대로) */
	public List<String> attendees(Integer meetingId) {
		return jdbc.queryForList("""
				select p.name from meeting_attendees a join people p on p.id = a.person_id
				 where a.meeting_id = ? order by a.position, p.name
				""", String.class, meetingId);
	}

	public List<SegmentResponse> segments(Integer meetingId) {
		return jdbc.query("select * from transcript_segments where meeting_id = ? order by start_ms, id",
				(row, n) -> new SegmentResponse(row.getInt("id"), row.getInt("meeting_id"), row.getInt("start_ms"),
						row.getInt("end_ms"), row.getString("text"), (Integer) row.getObject("speaker", Integer.class)),
				meetingId);
	}

	public Map<Integer, String> speakerNames(Integer meetingId) {
		Map<Integer, String> names = new LinkedHashMap<>();
		jdbc.query("select speaker, name from meeting_speakers where meeting_id = ? order by speaker",
				row -> {
					names.put(row.getInt("speaker"), row.getString("name"));
				}, meetingId);
		return names;
	}

	/** 참석자로 쓴 적이 있는 이름 (자동 완성에 쓴다) */
	public List<String> people() {
		return jdbc.queryForList("select name from people order by name", String.class);
	}

	private static MeetingSummaryResponse summary(ResultSet row, int n) throws SQLException {
		Timestamp endedAt = row.getTimestamp("ended_at");
		return new MeetingSummaryResponse(row.getInt("id"), row.getString("title"), row.getString("place"),
				row.getString("location"), instant(row.getTimestamp("started_at")), endedAt == null ? null : instant(endedAt),
				row.getString("status"), row.getString("audio_path") != null && !row.getString("audio_path").isEmpty(),
				row.getInt("attendee_count"));
	}

	private static Instant instant(Timestamp value) {
		return value.toInstant();
	}
}
