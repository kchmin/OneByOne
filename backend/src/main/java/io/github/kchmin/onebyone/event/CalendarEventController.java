package io.github.kchmin.onebyone.event;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/**
 * 일정 API. 기존 앱의 listEvents, createEvent, updateEvent, deleteEvent를 대신한다.
 * 주소가 /api/events가 아닌 것은 그 주소를 실시간 이벤트 연결이 쓰고 있어서다.
 */
@RestController
@RequestMapping("/api/calendar-events")
public class CalendarEventController {

	/** 일정이 바뀌면 열려 있는 다른 화면도 다시 읽게 한다. (기존 앱에는 없던 이벤트) */
	static final String CHANGED = "eventsChanged";

	private final EventService service;
	private final EventHub hub;

	public CalendarEventController(EventService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@GetMapping
	public List<EventResponse> list() {
		return service.list();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public EventResponse create(@RequestBody(required = false) JsonNode body) {
		EventResponse event = service.create(new Patch(body));
		hub.publish(CHANGED, Map.of());
		return event;
	}

	@PatchMapping("/{id}")
	public EventResponse update(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		EventResponse event = service.update(id, new Patch(body));
		hub.publish(CHANGED, Map.of());
		return event;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
		hub.publish(CHANGED, Map.of());
	}
}
