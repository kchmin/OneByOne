package io.github.kchmin.onebyone.meeting;

import java.util.HashSet;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.task.TaskService;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 회의록의 "할 일" 항목을 할 일 목록에 등록한다. 기존 앱의 importMeetingTasks를 옮겼다. */
@Service
public class MeetingTaskService {

	private final MeetingReader reader;
	private final TaskService tasks;
	private final JdbcTemplate jdbc;
	private final JsonMapper mapper = JsonMapper.builder().build();

	public MeetingTaskService(MeetingReader reader, TaskService tasks, JdbcTemplate jdbc) {
		this.reader = reader;
		this.tasks = tasks;
		this.jdbc = jdbc;
	}

	/**
	 * 이 회의에서 이미 등록한 것(제목이 같은 것)은 다시 등록하지 않는다.
	 *
	 * @return 새로 등록한 개수
	 */
	@Transactional
	public int importTasks(Integer meetingId) {
		MeetingResponse meeting = reader.find(meetingId).orElseThrow(() -> new NotFoundException("회의", meetingId));
		Set<String> have = new HashSet<>(
				jdbc.queryForList("select title from tasks where meeting_id = ?", String.class, meetingId));
		int added = 0;
		for (MinutesTasks.Item item : MinutesTasks.parse(meeting.minutes())) {
			if (!have.add(item.title())) {
				continue;
			}
			ObjectNode task = mapper.createObjectNode();
			task.put("title", item.title());
			task.put("assignee", item.assignee());
			task.put("notes", item.notes());
			tasks.create(new Patch(task), meetingId);
			added++;
		}
		return added;
	}
}
