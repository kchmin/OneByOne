package io.github.kchmin.onebyone.alert;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 알림에 쓰는 SQL. 기존 앱의 reminders.ts에 있던 문장을 그대로 옮겼다. */
@Repository
public class AlertRepository {

	private final JdbcTemplate jdbc;

	public AlertRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * 알림 시각이 지났고 아직 끝내지 않은 일을 찾아, 알렸다고 적고 돌려준다.
	 * 처음이거나 마지막으로 알린 지 repeatMinutes분이 지난 것만 나온다.
	 */
	@Transactional
	public List<TaskAlert> claimDue(int repeatMinutes) {
		return jdbc.query("""
				update tasks set reminded_at = now()
				where remind_at is not null and remind_at <= now() and status <> 'done'
				  and (reminded_at is null or reminded_at <= now() - make_interval(mins => ?))
				returning id, title, remind_at, due_date, start_time, priority
				""", (row, n) -> {
			// 날짜와 시각은 글자 그대로 읽는다. 시간대에 따라 값이 바뀌면 안 된다.
			String dueDate = row.getString("due_date");
			String startTime = row.getString("start_time");
			return new TaskAlert(row.getInt("id"), row.getString("title"), row.getTimestamp("remind_at").toInstant(),
					dueDate == null ? null : LocalDate.parse(dueDate),
					startTime == null ? null : startTime.substring(0, 5), row.getInt("priority"));
		}, repeatMinutes);
	}

	/** 몇 분 뒤에 다시 알리게 한다. 바뀐 줄 수를 돌려준다. */
	@Transactional
	public int snooze(Integer id, int minutes) {
		return jdbc.update("""
				update tasks set remind_at = now() + make_interval(mins => ?), reminded_at = null, updated_at = now()
				where id = ?
				""", minutes, id);
	}

	/** 완료 처리한다. 바뀐 줄 수를 돌려준다. */
	@Transactional
	public int complete(Integer id) {
		return jdbc.update("""
				update tasks set status = 'done', completed_at = coalesce(completed_at, now()), updated_at = now()
				where id = ?
				""", id);
	}
}
