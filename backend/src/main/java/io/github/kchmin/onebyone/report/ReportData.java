package io.github.kchmin.onebyone.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 보고서에 쓸 자료. DB에서 읽은 그대로다.
 *
 * @param tasks      모든 할 일 (기한 순)
 * @param meetings   기간 안에 시작한 회의
 * @param events     기간에 걸친 일정
 * @param nextEvents 기간 뒤 7일 안에 시작하는 일정
 * @param sprints    기간에 걸친 스프린트
 * @param blockers   기간 안의 데일리 스크럼에 적힌 막히는 점
 */
record ReportData(List<Task> tasks, List<Meeting> meetings, List<Event> events, List<Event> nextEvents,
		List<Sprint> sprints, List<Blocker> blockers) {

	record Task(String title, String status, String assignee, LocalDate startDate, LocalDate dueDate, Integer points,
			Instant completedAt, String sprint) {
	}

	/** @param attendees 참석자 이름을 ", "로 이은 것. 없으면 null */
	record Meeting(String title, String place, Instant startedAt, String minutes, String attendees) {
	}

	record Event(String title, String location, Instant startsAt, Instant endsAt, boolean allDay) {
	}

	/**
	 * @param total  전체 점수 (점수가 없는 일은 1점)
	 * @param burned 완료한 점수
	 * @param left   남은 일의 수
	 */
	record Sprint(String name, String goal, String status, LocalDate startDate, LocalDate endDate, int total,
			int burned, int left) {
	}

	record Blocker(LocalDate logDate, String blockers) {
	}
}
