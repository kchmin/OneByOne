package io.github.kchmin.onebyone.memo;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.common.RichText;
import io.github.kchmin.onebyone.memo.MemoLayout.Point;
import io.github.kchmin.onebyone.memo.MemoLayout.Rect;
import io.github.kchmin.onebyone.task.Task;
import io.github.kchmin.onebyone.task.TaskRepository;
import io.github.kchmin.onebyone.task.TaskResponse;
import io.github.kchmin.onebyone.task.TaskService;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** 메모판의 메모지. 규칙은 기존 앱의 work.ts와 같다. */
@Service
public class MemoService {

	private static final Set<String> COLORS = Set.of("yellow", "pink", "blue", "green", "purple");
	private static final int DEFAULT_COLUMNS = 4;

	private final MemoRepository memos;
	private final TaskRepository tasks;
	private final TaskService taskService;

	public MemoService(MemoRepository memos, TaskRepository tasks, TaskService taskService) {
		this.memos = memos;
		this.tasks = tasks;
		this.taskService = taskService;
	}

	@Transactional(readOnly = true)
	public List<MemoResponse> list() {
		List<Memo> all = memos.findAllByOrderByZAscIdAsc();
		Set<Integer> taskIds = all.stream().map(Memo::getTaskId).filter(Objects::nonNull).collect(Collectors.toSet());
		Map<Integer, String> statuses = tasks.findAllById(taskIds).stream()
				.collect(Collectors.toMap(Task::getId, Task::getStatus));
		return all.stream().map(memo -> MemoResponse.of(memo, statuses.get(memo.getTaskId()))).toList();
	}

	/** @param columns 메모판 한 줄에 들어가는 메모지 수 (빈자리를 찾는 데 쓴다) */
	@Transactional
	public MemoResponse create(Patch patch, Integer columns) {
		String content = Objects.requireNonNullElse(patch.text("content"), "");
		String color = patch.has("color") ? color(patch) : "yellow";
		return toResponse(insert(content, color, null, columns));
	}

	@Transactional
	public MemoResponse update(Integer id, Patch patch) {
		Memo memo = find(id);
		if (patch.has("content")) {
			String content = patch.text("content");
			if (content == null) {
				throw Patch.invalid("content");
			}
			memo.setContent(content);
			// 할 일과 연결된 메모지는 내용을 고치면 할 일의 제목과 메모도 따라 바뀐다.
			if (memo.getTaskId() != null) {
				RichText.Split split = RichText.splitFirstLine(content);
				tasks.findById(memo.getTaskId()).ifPresent(task -> {
					task.setTitle(split.title().isEmpty() ? "제목 없음" : split.title());
					task.setNotes(split.rest());
				});
			}
		}
		if (patch.has("color")) {
			memo.setColor(color(patch));
		}
		if (patch.has("pinned")) {
			memo.setPinned(required(patch.bool("pinned"), "pinned"));
		}
		if (patch.has("x")) {
			memo.setX(MemoLayout.clampPosition(required(patch.number("x"), "x")));
		}
		if (patch.has("y")) {
			memo.setY(MemoLayout.clampPosition(required(patch.number("y"), "y")));
		}
		if (patch.has("w")) {
			memo.setW(MemoLayout.clampSize(required(patch.number("w"), "w")));
		}
		if (patch.has("h")) {
			memo.setH(MemoLayout.clampSize(required(patch.number("h"), "h")));
		}
		// 맨 앞으로 가져오기
		if (Boolean.TRUE.equals(patch.bool("front"))) {
			memo.setZ(memos.maxZ() + 1);
		}
		return toResponse(memos.saveAndFlush(memo));
	}

	/** 없는 메모지를 지워도 오류가 아니다. 연결된 할 일은 그대로 남는다. */
	@Transactional
	public void delete(Integer id) {
		memos.findById(id).ifPresent(memos::delete);
	}

	/** 메모지를 할 일로 등록하고 둘을 연결한다. 이미 연결돼 있으면 그대로 돌려준다. */
	@Transactional
	public MemoResponse toTask(Integer id) {
		Memo memo = find(id);
		if (memo.getTaskId() != null) {
			return toResponse(memo);
		}
		RichText.Split split = RichText.splitFirstLine(memo.getContent());
		if (split.title().isEmpty()) {
			throw new BadRequestException("메모에 내용이 없습니다.");
		}
		ObjectNode body = JsonNodeFactory.instance.objectNode();
		body.put("title", split.title());
		body.put("notes", split.rest());
		TaskResponse task = taskService.create(new Patch(body));
		memo.setTaskId(task.id());
		return toResponse(memos.saveAndFlush(memo));
	}

	/** 할 일을 메모지로 붙이고 둘을 연결한다. 이미 붙어 있으면 그 메모지를 돌려준다. */
	@Transactional
	public MemoResponse fromTask(Integer taskId, Integer columns) {
		Memo existing = memos.findFirstByTaskIdOrderByIdAsc(taskId).orElse(null);
		if (existing != null) {
			return toResponse(existing);
		}
		Task task = tasks.findById(taskId).orElseThrow(() -> new NotFoundException("할 일", taskId));
		return toResponse(insert(RichText.joinTitleAndNotes(task.getTitle(), task.getNotes()), "yellow", taskId, columns));
	}

	/** 흩어진 메모지를 줄 맞춰 다시 놓는다. @param boardWidth 메모판의 폭(픽셀) */
	@Transactional
	public List<MemoResponse> tidy(Integer boardWidth) {
		int z = 0;
		for (Map.Entry<Memo, Point> entry : MemoLayout.tidy(memos.findAll(), boardWidth != null ? boardWidth : 0).entrySet()) {
			Memo memo = entry.getKey();
			memo.setX(entry.getValue().x());
			memo.setY(entry.getValue().y());
			memo.setZ(++z);
		}
		memos.flush();
		return list();
	}

	private Memo insert(String content, String color, Integer taskId, Integer columns) {
		List<Rect> taken = memos.findAll().stream().map(m -> new Rect(m.getX(), m.getY(), m.getW(), m.getH())).toList();
		Point at = MemoLayout.freeSlot(taken, columns != null && columns > 0 ? columns : DEFAULT_COLUMNS);
		Memo memo = new Memo();
		memo.setContent(content);
		memo.setColor(color);
		memo.setX(at.x());
		memo.setY(at.y());
		memo.setZ(memos.maxZ() + 1);
		memo.setTaskId(taskId);
		return memos.saveAndFlush(memo);
	}

	private Memo find(Integer id) {
		return memos.findById(id).orElseThrow(() -> new NotFoundException("메모", id));
	}

	private MemoResponse toResponse(Memo memo) {
		String status = memo.getTaskId() == null ? null
				: tasks.findById(memo.getTaskId()).map(Task::getStatus).orElse(null);
		return MemoResponse.of(memo, status);
	}

	private static String color(Patch patch) {
		String color = patch.text("color");
		if (color == null || !COLORS.contains(color)) {
			throw Patch.invalid("color");
		}
		return color;
	}

	private static <T> T required(T value, String field) {
		if (value == null) {
			throw Patch.invalid(field);
		}
		return value;
	}
}
