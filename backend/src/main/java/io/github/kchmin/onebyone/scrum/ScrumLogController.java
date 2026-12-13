package io.github.kchmin.onebyone.scrum;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/** 데일리 스크럼 API. 기존 앱의 listScrumLogs, saveScrumLog, deleteScrumLog를 대신한다. */
@RestController
@RequestMapping("/api/scrum-logs")
public class ScrumLogController {

	/** 기록이 바뀌면 열려 있는 다른 화면도 다시 읽게 한다. (기존 앱에는 없던 이벤트) */
	static final String CHANGED = "scrumLogsChanged";

	private final ScrumLogService service;
	private final EventHub hub;

	public ScrumLogController(ScrumLogService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@GetMapping
	public List<ScrumLogResponse> list() {
		return service.list();
	}

	/** 그 날짜의 기록을 저장한다. 이미 있으면 덮어쓴다. */
	@PutMapping
	public ScrumLogResponse save(@RequestBody(required = false) JsonNode body) {
		ScrumLogResponse log = service.save(new Patch(body));
		hub.publish(CHANGED, Map.of());
		return log;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
		hub.publish(CHANGED, Map.of());
	}
}
