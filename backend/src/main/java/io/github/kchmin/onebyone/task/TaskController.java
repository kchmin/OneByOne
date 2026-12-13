package io.github.kchmin.onebyone.task;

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
import io.github.kchmin.onebyone.memo.MemoController;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/** 할 일 API. 기존 앱의 listTasks, createTask, updateTask, deleteTask를 대신한다. */
@RestController
@RequestMapping("/api/tasks")
public class TaskController {

	/** 할 일이 바뀌면 열려 있는 다른 화면도 다시 읽게 한다. */
	static final String CHANGED = "tasksChanged";

	private final TaskService service;
	private final EventHub events;

	public TaskController(TaskService service, EventHub events) {
		this.service = service;
		this.events = events;
	}

	@GetMapping
	public List<TaskResponse> list() {
		return service.list();
	}

	@GetMapping("/{id}")
	public TaskResponse get(@PathVariable Integer id) {
		return service.get(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public TaskResponse create(@RequestBody(required = false) JsonNode body) {
		TaskResponse task = service.create(new Patch(body));
		events.publish(CHANGED, Map.of());
		return task;
	}

	@PatchMapping("/{id}")
	public TaskResponse update(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		TaskResponse task = service.update(id, new Patch(body));
		events.publish(CHANGED, Map.of());
		// 연결된 메모지의 내용이나 완료 표시도 바뀐다.
		if (task.memoId() != null) {
			events.publish(MemoController.CHANGED, Map.of());
		}
		return task;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
		events.publish(CHANGED, Map.of());
		// 연결돼 있던 메모지는 남고 연결만 풀린다.
		events.publish(MemoController.CHANGED, Map.of());
	}
}
