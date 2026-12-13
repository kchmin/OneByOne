package io.github.kchmin.onebyone.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;

/** 달력에 직접 등록하는 일정. 규칙은 기존 앱의 work.ts와 같다. */
@Service
public class EventService {

	private final CalendarEventRepository events;

	public EventService(CalendarEventRepository events) {
		this.events = events;
	}

	@Transactional(readOnly = true)
	public List<EventResponse> list() {
		return events.findAllByOrderByStartsAtAscIdAsc().stream().map(EventResponse::of).toList();
	}

	@Transactional
	public EventResponse create(Patch patch) {
		CalendarEvent event = new CalendarEvent();
		String title = patch.text("title");
		event.setTitle(title == null || title.isBlank() ? "새 일정" : title.trim());
		event.setNotes(Objects.requireNonNullElse(patch.text("notes"), ""));
		event.setLocation(Objects.requireNonNullElse(patch.text("location"), ""));
		event.setStartsAt(Objects.requireNonNullElseGet(patch.instant("startsAt"), Instant::now));
		event.setEndsAt(patch.instant("endsAt"));
		event.setAllDay(Objects.requireNonNullElse(patch.bool("allDay"), false));
		return EventResponse.of(events.saveAndFlush(event));
	}

	/** 보낸 항목만 바꾼다. */
	@Transactional
	public EventResponse update(Integer id, Patch patch) {
		CalendarEvent event = events.findById(id).orElseThrow(() -> new NotFoundException("일정", id));
		if (patch.has("title")) {
			String title = patch.text("title");
			event.setTitle(title == null || title.isBlank() ? "제목 없음" : title.trim());
		}
		if (patch.has("notes")) {
			event.setNotes(required(patch.text("notes"), "notes"));
		}
		if (patch.has("location")) {
			event.setLocation(required(patch.text("location"), "location"));
		}
		if (patch.has("startsAt")) {
			event.setStartsAt(required(patch.instant("startsAt"), "startsAt"));
		}
		if (patch.has("endsAt")) {
			event.setEndsAt(patch.instant("endsAt"));
		}
		if (patch.has("allDay")) {
			event.setAllDay(required(patch.bool("allDay"), "allDay"));
		}
		return EventResponse.of(events.saveAndFlush(event));
	}

	/** 없는 일정을 지워도 오류가 아니다. */
	@Transactional
	public void delete(Integer id) {
		events.findById(id).ifPresent(events::delete);
	}

	private static <T> T required(T value, String field) {
		if (value == null) {
			throw Patch.invalid(field);
		}
		return value;
	}
}
