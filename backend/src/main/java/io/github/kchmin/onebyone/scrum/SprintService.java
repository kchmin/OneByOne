package io.github.kchmin.onebyone.scrum;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.task.TaskRepository;

/** 스프린트. 규칙은 기존 앱의 scrum.ts와 같다. */
@Service
public class SprintService {

	private static final Set<String> STATUSES = Set.of("planned", "active", "done");
	private static final String ACTIVE = "active";

	private final SprintRepository sprints;
	private final TaskRepository tasks;

	public SprintService(SprintRepository sprints, TaskRepository tasks) {
		this.sprints = sprints;
		this.tasks = tasks;
	}

	@Transactional(readOnly = true)
	public List<SprintResponse> list() {
		return sprints.findAllByOrderByStartDateDescIdDesc().stream().map(SprintResponse::of).toList();
	}

	@Transactional
	public SprintResponse create(Patch patch) {
		LocalDate start = patch.date("startDate");
		LocalDate end = patch.date("endDate");
		if (start == null || end == null) {
			throw new BadRequestException("스프린트 기간을 입력하세요.");
		}
		Sprint sprint = new Sprint();
		String name = patch.text("name");
		sprint.setName(name == null || name.isBlank() ? "새 스프린트" : name.trim());
		sprint.setGoal(Objects.requireNonNullElse(patch.text("goal"), ""));
		setDates(sprint, start, end);
		return SprintResponse.of(sprints.saveAndFlush(sprint));
	}

	/** 보낸 항목만 바꾼다. */
	@Transactional
	public SprintResponse update(Integer id, Patch patch) {
		Sprint sprint = find(id);
		if (patch.has("status")) {
			String status = patch.text("status");
			if (status == null || !STATUSES.contains(status)) {
				throw Patch.invalid("status");
			}
			// 진행 중인 스프린트는 하나만 둔다.
			if (ACTIVE.equals(status) && !ACTIVE.equals(sprint.getStatus())) {
				sprints.findFirstByStatusAndIdNot(ACTIVE, id).ifPresent(other -> {
					throw new BadRequestException(
							"이미 진행 중인 스프린트가 있습니다: " + other.getName() + "\n먼저 그 스프린트를 종료하세요.");
				});
			}
			sprint.setStatus(status);
		}
		if (patch.has("name")) {
			String name = patch.text("name");
			sprint.setName(name == null || name.isBlank() ? "이름 없는 스프린트" : name.trim());
		}
		if (patch.has("goal")) {
			sprint.setGoal(required(patch.text("goal"), "goal"));
		}
		LocalDate start = patch.has("startDate") ? required(patch.date("startDate"), "startDate") : sprint.getStartDate();
		LocalDate end = patch.has("endDate") ? required(patch.date("endDate"), "endDate") : sprint.getEndDate();
		setDates(sprint, start, end);
		return SprintResponse.of(sprints.saveAndFlush(sprint));
	}

	/** 스프린트를 지운다. 들어 있던 할 일은 지워지지 않고 백로그로 돌아간다. 없는 스프린트를 지워도 오류가 아니다. */
	@Transactional
	public void delete(Integer id) {
		if (!sprints.existsById(id)) {
			return;
		}
		tasks.leaveSprint(id);
		sprints.deleteById(id);
	}

	/** 스프린트를 종료한다. 끝내지 못한 할 일은 백로그로 돌려보내고 그 개수를 돌려준다. */
	@Transactional
	public int complete(Integer id) {
		find(id);
		int moved = tasks.moveOpenTasksToBacklog(id);
		Sprint sprint = find(id);
		sprint.setStatus("done");
		sprints.saveAndFlush(sprint);
		return moved;
	}

	/** 시작일과 종료일이 뒤바뀌어 들어오면 바로잡는다. */
	private static void setDates(Sprint sprint, LocalDate start, LocalDate end) {
		sprint.setStartDate(start.isAfter(end) ? end : start);
		sprint.setEndDate(start.isAfter(end) ? start : end);
	}

	private Sprint find(Integer id) {
		return sprints.findById(id).orElseThrow(() -> new NotFoundException("스프린트", id));
	}

	private static <T> T required(T value, String field) {
		if (value == null) {
			throw Patch.invalid(field);
		}
		return value;
	}
}
