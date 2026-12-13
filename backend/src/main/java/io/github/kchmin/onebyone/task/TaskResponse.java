package io.github.kchmin.onebyone.task;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 화면으로 보내는 할 일. 기존 앱의 Task와 같은 모양이다. */
public record TaskResponse(
		Integer id,
		String title,
		String notes,
		String status,
		int priority,
		LocalDate startDate,
		LocalDate dueDate,
		String startTime,
		String endTime,
		Instant remindAt,
		double position,
		String assignee,
		Integer meetingId,
		String meetingTitle,
		Integer memoId,
		Integer sprintId,
		Integer points,
		List<String> tags,
		List<ChecklistItem> checklist,
		Instant createdAt,
		Instant completedAt) {

	private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

	public static TaskResponse of(Task task, String meetingTitle, Integer memoId) {
		return new TaskResponse(
				task.getId(),
				task.getTitle(),
				task.getNotes(),
				task.getStatus(),
				task.getPriority(),
				task.getStartDate(),
				task.getDueDate(),
				// DB는 초까지 갖고 있지만 화면은 분까지만 쓴다.
				hhmm(task.getStartTime()),
				hhmm(task.getEndTime()),
				task.getRemindAt(),
				task.getPosition(),
				task.getAssignee(),
				task.getMeetingId(),
				meetingTitle,
				memoId,
				task.getSprintId(),
				task.getPoints() == null ? null : task.getPoints().intValue(),
				task.getTags() == null ? List.of() : List.of(task.getTags()),
				task.getChecklist() == null ? List.of() : task.getChecklist(),
				task.getCreatedAt(),
				task.getCompletedAt());
	}

	private static String hhmm(LocalTime time) {
		return time == null ? null : time.format(HH_MM);
	}
}
