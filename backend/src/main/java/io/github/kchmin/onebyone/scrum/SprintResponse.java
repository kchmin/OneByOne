package io.github.kchmin.onebyone.scrum;

import java.time.LocalDate;

/** 화면에 보내는 스프린트. 기존 앱의 Sprint 타입과 같은 모양이다. */
public record SprintResponse(Integer id, String name, String goal, LocalDate startDate, LocalDate endDate,
		String status) {

	static SprintResponse of(Sprint sprint) {
		return new SprintResponse(sprint.getId(), sprint.getName(), sprint.getGoal(), sprint.getStartDate(),
				sprint.getEndDate(), sprint.getStatus());
	}
}
