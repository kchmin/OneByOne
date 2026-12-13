package io.github.kchmin.onebyone.realtime;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 서버에서 화면으로 소식을 밀어 주는 곳 (SSE).
 * 기존 앱이 화면으로 보내던 이벤트(받아 적은 문장, 작성 중인 글, 진행률 등)를 대신한다.
 * 기능 쪽에서는 {@link #publish(String, Object)}만 부르면 열려 있는 모든 화면에 전달된다.
 */
@Component
public class EventHub {

	/** 연결 직후 화면에 보내는 이벤트. 화면은 이것으로 연결됐음을 안다. */
	public static final String CONNECTED = "connected";

	/** 연결이 살아 있음을 알리는 이벤트. 화면은 이것이 한동안 오지 않으면 끊긴 것으로 보고 다시 잇는다. */
	public static final String PING = "ping";

	private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<>();

	/** 화면 하나의 연결을 만든다. 끊기면 스스로 목록에서 빠진다. */
	public SseEmitter subscribe() {
		// 0: 서버가 먼저 끊지 않는다. 끊기면 브라우저가 다시 잇는다.
		SseEmitter emitter = new SseEmitter(0L);
		emitter.onCompletion(() -> emitters.remove(emitter));
		emitter.onTimeout(() -> emitters.remove(emitter));
		emitter.onError(error -> emitters.remove(emitter));
		emitters.add(emitter);
		send(emitter, SseEmitter.event().name(CONNECTED).data("{}"));
		return emitter;
	}

	/**
	 * 열려 있는 모든 화면에 보낸다.
	 *
	 * @param type    이벤트 이름 (예: tasksChanged)
	 * @param payload JSON으로 바뀌어 전달되는 내용
	 */
	public void publish(String type, Object payload) {
		for (SseEmitter emitter : emitters) {
			send(emitter, SseEmitter.event().name(type).data(payload));
		}
	}

	/**
	 * 주기적으로 신호를 보낸다. 중간 장비가 조용한 연결을 끊지 않게 하고, 화면이 끊김을 알아챌 수 있게 한다.
	 * 끊긴 연결도 이때 정리된다. 주기를 바꾸면 화면의 기다리는 시간(frontend/src/api/events.ts)도 함께 바꾼다.
	 */
	@Scheduled(fixedRate = 10_000)
	public void heartbeat() {
		for (SseEmitter emitter : emitters) {
			send(emitter, SseEmitter.event().name(PING).data("{}"));
		}
	}

	public int connectionCount() {
		return emitters.size();
	}

	private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
		try {
			emitter.send(event);
		} catch (IOException | IllegalStateException ex) {
			// 화면이 닫혔다. 목록에서 빼고 넘어간다.
			emitters.remove(emitter);
		}
	}
}
