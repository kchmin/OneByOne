package io.github.kchmin.onebyone.realtime;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 화면이 서버의 소식을 받으려고 여는 연결 */
@RestController
@RequestMapping("/api")
public class EventController {

	private final EventHub hub;

	public EventController(EventHub hub) {
		this.hub = hub;
	}

	@GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter events() {
		return hub.subscribe();
	}
}
