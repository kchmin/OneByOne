package io.github.kchmin.onebyone.event;

import java.time.Instant;

/** 화면으로 보내는 일정. 기존 앱의 CalendarEvent와 같은 모양이다. */
public record EventResponse(Integer id, String title, String notes, String location, Instant startsAt, Instant endsAt,
		boolean allDay) {

	public static EventResponse of(CalendarEvent event) {
		return new EventResponse(event.getId(), event.getTitle(), event.getNotes(), event.getLocation(),
				event.getStartsAt(), event.getEndsAt(), Boolean.TRUE.equals(event.getAllDay()));
	}
}
