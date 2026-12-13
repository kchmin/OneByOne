package io.github.kchmin.onebyone.scrum;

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

/** 스프린트 API. 기존 앱의 listSprints, createSprint, updateSprint, deleteSprint, completeSprint를 대신한다. */
@RestController
@RequestMapping("/api/sprints")
public class SprintController {

	/** 스프린트가 바뀌면 열려 있는 다른 화면도 다시 읽게 한다. (기존 앱에는 없던 이벤트) */
	static final String CHANGED = "sprintsChanged";
	private static final String TASKS_CHANGED = "tasksChanged";

	private final SprintService service;
	private final EventHub hub;

	public SprintController(SprintService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@GetMapping
	public List<SprintResponse> list() {
		return service.list();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public SprintResponse create(@RequestBody(required = false) JsonNode body) {
		SprintResponse sprint = service.create(new Patch(body));
		hub.publish(CHANGED, Map.of());
		return sprint;
	}

	@PatchMapping("/{id}")
	public SprintResponse update(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		SprintResponse sprint = service.update(id, new Patch(body));
		hub.publish(CHANGED, Map.of());
		return sprint;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
		hub.publish(CHANGED, Map.of());
		// 들어 있던 할 일이 백로그로 돌아갔다.
		hub.publish(TASKS_CHANGED, Map.of());
	}

	/** 스프린트를 종료한다. 끝내지 못해 백로그로 돌아간 할 일의 수를 돌려준다. */
	@PostMapping("/{id}/complete")
	public Map<String, Integer> complete(@PathVariable Integer id) {
		int moved = service.complete(id);
		hub.publish(CHANGED, Map.of());
		hub.publish(TASKS_CHANGED, Map.of());
		return Map.of("moved", moved);
	}
}
