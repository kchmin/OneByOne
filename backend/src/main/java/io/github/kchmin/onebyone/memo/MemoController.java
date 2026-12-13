package io.github.kchmin.onebyone.memo;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/**
 * 메모 API. 기존 앱의 listMemos, createMemo, updateMemo, deleteMemo, memoToTask, taskToMemo, tidyMemos를 대신한다.
 */
@RestController
@RequestMapping("/api/memos")
public class MemoController {

	/** 메모가 바뀌면 열려 있는 다른 화면도 다시 읽게 한다. (기존 앱의 onMemosChanged) */
	public static final String CHANGED = "memosChanged";
	private static final String TASKS_CHANGED = "tasksChanged";

	private final MemoService service;
	private final EventHub hub;

	public MemoController(MemoService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@GetMapping
	public List<MemoResponse> list() {
		return service.list();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public MemoResponse create(@RequestBody(required = false) JsonNode body,
			@RequestParam(required = false) Integer columns) {
		MemoResponse memo = service.create(new Patch(body), columns);
		hub.publish(CHANGED, Map.of());
		return memo;
	}

	@PatchMapping("/{id}")
	public MemoResponse update(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		Patch patch = new Patch(body);
		MemoResponse memo = service.update(id, patch);
		hub.publish(CHANGED, Map.of());
		// 연결된 할 일의 제목과 메모도 바뀌었다.
		if (memo.taskId() != null && patch.has("content")) {
			hub.publish(TASKS_CHANGED, Map.of());
		}
		return memo;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
		hub.publish(CHANGED, Map.of());
		// 할 일의 "메모지와 연결됨" 표시가 없어진다.
		hub.publish(TASKS_CHANGED, Map.of());
	}

	/** 메모지를 할 일로 등록한다. */
	@PostMapping("/{id}/to-task")
	public MemoResponse toTask(@PathVariable Integer id) {
		MemoResponse memo = service.toTask(id);
		hub.publish(CHANGED, Map.of());
		hub.publish(TASKS_CHANGED, Map.of());
		return memo;
	}

	/** 할 일을 메모지로 붙인다. */
	@PostMapping("/from-task/{taskId}")
	public MemoResponse fromTask(@PathVariable Integer taskId, @RequestParam(required = false) Integer columns) {
		MemoResponse memo = service.fromTask(taskId, columns);
		hub.publish(CHANGED, Map.of());
		hub.publish(TASKS_CHANGED, Map.of());
		return memo;
	}

	/** 메모지를 줄 맞춰 다시 놓고 전체 목록을 돌려준다. */
	@PostMapping("/tidy")
	public List<MemoResponse> tidy(@RequestParam(required = false) Integer boardWidth) {
		List<MemoResponse> all = service.tidy(boardWidth);
		hub.publish(CHANGED, Map.of());
		return all;
	}
}
