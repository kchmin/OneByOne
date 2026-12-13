package io.github.kchmin.onebyone.task;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.attachment.AttachmentService;
import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.common.RichText;
import io.github.kchmin.onebyone.meeting.MeetingRepository;
import io.github.kchmin.onebyone.memo.Memo;
import io.github.kchmin.onebyone.memo.MemoRepository;
import io.github.kchmin.onebyone.scrum.SprintRepository;
import tools.jackson.databind.JsonNode;

/** 할 일. 규칙은 기존 앱의 work.ts와 같다. */
@Service
public class TaskService {

	private static final Set<String> STATUSES = Set.of("todo", "doing", "done");
	private static final int MAX_TAGS = 20;

	private final TaskRepository tasks;
	private final MeetingRepository meetings;
	private final MemoRepository memos;
	private final SprintRepository sprints;
	private final AttachmentService attachments;

	public TaskService(TaskRepository tasks, MeetingRepository meetings, MemoRepository memos,
			SprintRepository sprints, AttachmentService attachments) {
		this.tasks = tasks;
		this.meetings = meetings;
		this.memos = memos;
		this.sprints = sprints;
		this.attachments = attachments;
	}

	@Transactional(readOnly = true)
	public List<TaskResponse> list() {
		List<Task> all = tasks.findAllByOrderByPositionAscIdAsc();
		Set<Integer> meetingIds = new LinkedHashSet<>();
		for (Task task : all) {
			if (task.getMeetingId() != null) {
				meetingIds.add(task.getMeetingId());
			}
		}
		Map<Integer, String> titles = new HashMap<>();
		if (!meetingIds.isEmpty()) {
			for (Object[] row : meetings.findTitles(meetingIds)) {
				titles.put((Integer) row[0], (String) row[1]);
			}
		}
		Map<Integer, Integer> memoIds = new HashMap<>();
		for (Object[] row : memos.findMemoIdsByTask()) {
			memoIds.put((Integer) row[0], (Integer) row[1]);
		}
		return all.stream()
				.map(task -> TaskResponse.of(task, titles.get(task.getMeetingId()), memoIds.get(task.getId())))
				.toList();
	}

	@Transactional(readOnly = true)
	public TaskResponse get(Integer id) {
		return toResponse(find(id));
	}

	@Transactional
	public TaskResponse create(Patch patch) {
		return create(patch, null);
	}

	/** @param meetingId 회의록에서 만든 할 일이면 그 회의 */
	@Transactional
	public TaskResponse create(Patch patch, Integer meetingId) {
		Task task = new Task();
		String title = patch.text("title");
		task.setTitle(title == null || title.isBlank() ? "새 할 일" : title.trim());
		task.setNotes(Objects.requireNonNullElse(patch.text("notes"), ""));
		String status = Objects.requireNonNullElse(status(patch), "todo");
		task.setStatus(status);
		task.setPriority(Objects.requireNonNullElse(smallint(patch, "priority"), (short) 0));
		task.setStartDate(patch.date("startDate"));
		task.setDueDate(patch.date("dueDate"));
		task.setStartTime(patch.time("startTime"));
		task.setEndTime(patch.time("endTime"));
		task.setRemindAt(patch.instant("remindAt"));
		Double position = patch.number("position");
		task.setPosition(position != null ? position : tasks.maxPosition() + 1);
		task.setAssignee(Objects.requireNonNullElse(patch.text("assignee"), ""));
		task.setMeetingId(meetingId);
		task.setSprintId(sprintId(patch));
		task.setPoints(smallint(patch, "points"));
		task.setTags(cleanTags(patch.get("tags")));
		task.setChecklist(cleanChecklist(patch.get("checklist")));
		if ("done".equals(status)) {
			task.setCompletedAt(Instant.now());
		}
		return toResponse(tasks.saveAndFlush(task));
	}

	/** 보낸 항목만 바꾼다. */
	@Transactional
	public TaskResponse update(Integer id, Patch patch) {
		Task task = find(id);
		if (patch.has("title")) {
			String title = patch.text("title");
			task.setTitle(title == null || title.isBlank() ? "제목 없음" : title.trim());
		}
		if (patch.has("notes")) {
			task.setNotes(required(patch.text("notes"), "notes"));
		}
		String status = status(patch);
		if (status != null) {
			task.setStatus(status);
			// 완료로 바꾸면 완료 시각을 남기고, 되돌리면 지운다.
			if ("done".equals(status)) {
				if (task.getCompletedAt() == null) {
					task.setCompletedAt(Instant.now());
				}
			} else {
				task.setCompletedAt(null);
			}
		}
		if (patch.has("priority")) {
			task.setPriority(required(smallint(patch, "priority"), "priority"));
		}
		if (patch.has("startDate")) {
			task.setStartDate(patch.date("startDate"));
		}
		if (patch.has("dueDate")) {
			task.setDueDate(patch.date("dueDate"));
		}
		if (patch.has("startTime")) {
			task.setStartTime(patch.time("startTime"));
		}
		if (patch.has("endTime")) {
			task.setEndTime(patch.time("endTime"));
		}
		if (patch.has("remindAt")) {
			Instant remindAt = patch.instant("remindAt");
			// 알림 시각을 바꾸면 이미 울린 알림도 새 시각에 다시 울리게 한다. 시각이 그대로면 다시 울리지 않는다.
			if (!Objects.equals(remindAt, task.getRemindAt())) {
				task.setRemindedAt(null);
			}
			task.setRemindAt(remindAt);
		}
		if (patch.has("position")) {
			task.setPosition(required(patch.number("position"), "position"));
		}
		if (patch.has("assignee")) {
			task.setAssignee(required(patch.text("assignee"), "assignee"));
		}
		if (patch.has("sprintId")) {
			task.setSprintId(sprintId(patch));
		}
		if (patch.has("points")) {
			task.setPoints(smallint(patch, "points"));
		}
		if (patch.has("tags")) {
			task.setTags(cleanTags(patch.get("tags")));
		}
		if (patch.has("checklist")) {
			task.setChecklist(cleanChecklist(patch.get("checklist")));
		}
		tasks.saveAndFlush(task);
		// 메모지와 연결된 할 일은 제목이나 메모를 고치면 메모지 내용도 따라 바뀐다.
		if (patch.has("title") || patch.has("notes")) {
			for (Memo memo : memos.findByTaskId(id)) {
				memo.setContent(RichText.joinTitleAndNotes(task.getTitle(), task.getNotes()));
			}
		}
		return toResponse(task);
	}

	/** 없는 할 일을 지워도 오류가 아니다. 붙어 있던 파일도 함께 지운다. */
	@Transactional
	public void delete(Integer id) {
		tasks.findById(id).ifPresent(tasks::delete);
		attachments.removeOwner("task", id);
	}

	private Task find(Integer id) {
		return tasks.findById(id).orElseThrow(() -> new NotFoundException("할 일", id));
	}

	private TaskResponse toResponse(Task task) {
		String meetingTitle = null;
		if (task.getMeetingId() != null) {
			for (Object[] row : meetings.findTitles(List.of(task.getMeetingId()))) {
				meetingTitle = (String) row[1];
			}
		}
		Integer memoId = memos.findByTaskId(task.getId()).stream().map(Memo::getId).min(Integer::compare).orElse(null);
		return TaskResponse.of(task, meetingTitle, memoId);
	}

	private static String status(Patch patch) {
		String status = patch.text("status");
		if (status != null && !STATUSES.contains(status)) {
			throw Patch.invalid("status");
		}
		return status;
	}

	private static Short smallint(Patch patch, String field) {
		Integer value = patch.integer(field);
		if (value == null) {
			return null;
		}
		// 중요도는 음수도 쓴다(-1: 낮음). 포인트는 0 이상이다.
		if (value < ("priority".equals(field) ? Short.MIN_VALUE : 0) || value > Short.MAX_VALUE) {
			throw Patch.invalid(field);
		}
		return value.shortValue();
	}

	private Integer sprintId(Patch patch) {
		Integer sprintId = patch.integer("sprintId");
		if (sprintId != null && !sprints.existsById(sprintId)) {
			throw new BadRequestException("스프린트를 찾을 수 없습니다.");
		}
		return sprintId;
	}

	private static <T> T required(T value, String field) {
		if (value == null) {
			throw Patch.invalid(field);
		}
		return value;
	}

	/** 꼬리표: 앞의 #과 빈칸을 떼고, 같은 것은 하나만 남긴다. */
	static String[] cleanTags(JsonNode tags) {
		Set<String> cleaned = new LinkedHashSet<>();
		if (tags != null) {
			if (!tags.isArray()) {
				throw Patch.invalid("tags");
			}
			for (JsonNode tag : tags) {
				if (!tag.isString()) {
					throw Patch.invalid("tags");
				}
				String text = tag.asString().replaceFirst("^#+", "").trim();
				if (!text.isEmpty()) {
					cleaned.add(text);
				}
			}
		}
		return cleaned.stream().limit(MAX_TAGS).toArray(String[]::new);
	}

	/** 하위 할 일: 내용이 빈 줄은 버린다. */
	static List<ChecklistItem> cleanChecklist(JsonNode list) {
		List<ChecklistItem> cleaned = new ArrayList<>();
		if (list != null) {
			if (!list.isArray()) {
				throw Patch.invalid("checklist");
			}
			for (JsonNode item : list) {
				JsonNode text = item.get("text");
				String value = text == null || text.isNull() ? "" : text.asString().trim();
				if (!value.isEmpty()) {
					cleaned.add(new ChecklistItem(value, item.path("done").asBoolean(false)));
				}
			}
		}
		return cleaned;
	}
}
