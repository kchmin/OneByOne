package io.github.kchmin.onebyone.alert;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/** 할 일 알림 API. 기존 앱의 listAlerts, dismissAlert, snoozeAlert, completeAlert를 대신한다. */
@RestController
@RequestMapping("/api/alerts")
public class AlertController {

	/** 떠 있는 알림이 바뀌면 전체 목록을 보낸다. (기존 앱의 onAlerts) */
	static final String ALERTS = "alerts";
	private static final String TASKS_CHANGED = "tasksChanged";

	private final AlertService service;
	private final EventHub hub;

	public AlertController(AlertService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@GetMapping
	public List<TaskAlert> list() {
		return service.list();
	}

	/** 모두 확인 */
	@PostMapping("/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void dismissAll() {
		service.dismissAll();
		publish(false);
	}

	/** 확인 */
	@PostMapping("/{id}/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void dismiss(@PathVariable Integer id) {
		service.dismiss(id);
		publish(false);
	}

	/** 몇 분 뒤에 다시 알림: {"minutes": 10} */
	@PostMapping("/{id}/snooze")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void snooze(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		Integer minutes = new Patch(body).integer("minutes");
		if (minutes == null) {
			throw new BadRequestException("minutes를 적어 주세요.");
		}
		service.snooze(id, minutes);
		publish(true);
	}

	/** 완료 처리 */
	@PostMapping("/{id}/complete")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void complete(@PathVariable Integer id) {
		service.complete(id);
		publish(true);
	}

	private void publish(boolean isTaskChanged) {
		hub.publish(ALERTS, service.list());
		if (isTaskChanged) {
			hub.publish(TASKS_CHANGED, Map.of());
		}
	}
}
