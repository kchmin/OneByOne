package io.github.kchmin.onebyone.meeting;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.attachment.AttachmentService;
import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;
import tools.jackson.databind.JsonNode;

/** 회의. 규칙은 기존 앱의 db.ts와 같다. */
@Service
public class MeetingService {

	private final MeetingRepository meetings;
	private final MeetingReader reader;
	private final JdbcTemplate jdbc;
	private final AttachmentService attachments;
	private final RecordingService recording;
	private final ImportService importer;

	public MeetingService(MeetingRepository meetings, MeetingReader reader, JdbcTemplate jdbc,
			AttachmentService attachments, RecordingService recording, ImportService importer) {
		this.recording = recording;
		this.importer = importer;
		this.meetings = meetings;
		this.reader = reader;
		this.jdbc = jdbc;
		this.attachments = attachments;
	}

	/** @param query 찾을 말. 비어 있으면 모두 */
	@Transactional(readOnly = true)
	public List<MeetingSummaryResponse> list(String query) {
		String q = query == null ? "" : query.strip();
		if (q.isEmpty()) {
			return reader.list();
		}
		// %, _는 글자 그대로 찾는다.
		return reader.search("%" + q.replaceAll("[\\\\%_]", "\\\\$0") + "%");
	}

	@Transactional(readOnly = true)
	public MeetingResponse get(Integer id) {
		return reader.find(id).orElseThrow(() -> new NotFoundException("회의", id));
	}

	@Transactional
	public MeetingResponse create(Patch patch) {
		Meeting meeting = new Meeting();
		String title = patch.text("title");
		meeting.setTitle(title == null || title.isBlank() ? "새 회의" : title.trim());
		meeting.setPlace(Objects.requireNonNullElse(patch.text("place"), ""));
		meeting.setLocation(Objects.requireNonNullElse(patch.text("location"), ""));
		meeting.setStartedAt(Objects.requireNonNullElseGet(patch.instant("startedAt"), Instant::now));
		Integer id = meetings.saveAndFlush(meeting).getId();
		if (patch.has("attendees")) {
			setAttendees(id, names(patch));
		}
		return get(id);
	}

	/** 보낸 항목만 바꾼다. */
	@Transactional
	public MeetingResponse update(Integer id, Patch patch) {
		Meeting meeting = meetings.findById(id).orElseThrow(() -> new NotFoundException("회의", id));
		if (patch.has("title")) {
			String title = patch.text("title");
			meeting.setTitle(title == null || title.isBlank() ? "제목 없는 회의" : title.trim());
		}
		if (patch.has("place")) {
			meeting.setPlace(required(patch.text("place"), "place"));
		}
		if (patch.has("location")) {
			meeting.setLocation(required(patch.text("location"), "location"));
		}
		if (patch.has("startedAt")) {
			meeting.setStartedAt(required(patch.instant("startedAt"), "startedAt"));
		}
		if (patch.has("endedAt")) {
			meeting.setEndedAt(patch.instant("endedAt"));
		}
		if (patch.has("minutes")) {
			meeting.setMinutes(required(patch.text("minutes"), "minutes"));
		}
		meetings.saveAndFlush(meeting);
		if (patch.has("attendees")) {
			setAttendees(id, names(patch));
			// 참석자만 바꿔도 회의를 고친 시각을 남긴다.
			jdbc.update("update meetings set updated_at = now() where id = ?", id);
		}
		return get(id);
	}

	/**
	 * 회의를 지운다. 받아 적은 글, 참석자, 첨부 파일도 함께 지워지고, 이 회의에서 나온 할 일은 남는다.
	 * 없는 회의를 지워도 오류가 아니다.
	 */
	@Transactional
	public void delete(Integer id) {
		if (recording.recordingMeetingId().filter(id::equals).isPresent()) {
			throw new BadRequestException("녹음 중인 회의는 삭제할 수 없습니다.");
		}
		if (importer.isBusy(id)) {
			throw new BadRequestException("녹음 파일을 처리하는 중에는 삭제할 수 없습니다.");
		}
		Meeting meeting = meetings.findById(id).orElse(null);
		if (meeting == null) {
			return;
		}
		String audioPath = meeting.getAudioPath();
		meetings.delete(meeting);
		meetings.flush();
		attachments.removeOwner("meeting", id);
		deleteRecorded(audioPath);
	}

	/**
	 * 웹에서 녹음한 파일을 지운다. 기존 앱이 PC에 저장한 녹음 파일은 건드리지 않는다(첨부 파일과 같은 방침).
	 * 파일 이름의 앞머리로 구분한다.
	 */
	private static void deleteRecorded(String audioPath) {
		if (audioPath == null || audioPath.isBlank()) {
			return;
		}
		try {
			Path path = Path.of(audioPath);
			if (path.getFileName().toString().startsWith(RecordingService.FILE_PREFIX)) {
				Files.deleteIfExists(path);
			}
		} catch (InvalidPathException | java.io.IOException ex) {
			// 파일을 지우지 못해도 회의는 지워진다.
		}
	}

	@Transactional(readOnly = true)
	public List<String> people() {
		return reader.people();
	}

	/** 녹음 파일. 녹음이 없거나 파일이 없으면 찾을 수 없다고 알린다. */
	@Transactional(readOnly = true)
	public Path audio(Integer id) {
		Meeting meeting = meetings.findById(id).orElseThrow(() -> new NotFoundException("회의", id));
		String stored = meeting.getAudioPath();
		if (stored == null || stored.isBlank()) {
			throw new NotFoundException("녹음 파일", id);
		}
		try {
			Path path = Path.of(stored);
			if (Files.isRegularFile(path)) {
				return path;
			}
		} catch (InvalidPathException ex) {
			// 경로로 쓸 수 없는 값이면 파일도 없다.
		}
		throw new NotFoundException("녹음 파일", id);
	}

	/** 참석자를 통째로 바꾼다. 처음 나온 이름은 people에 등록된다. */
	private void setAttendees(Integer meetingId, List<String> names) {
		jdbc.update("delete from meeting_attendees where meeting_id = ?", meetingId);
		int position = 0;
		for (String name : names) {
			Integer personId = jdbc.queryForObject("""
					insert into people (name) values (?)
					on conflict (name) do update set name = excluded.name returning id
					""", Integer.class, name);
			jdbc.update("insert into meeting_attendees (meeting_id, person_id, position) values (?, ?, ?)", meetingId,
					personId, position++);
		}
	}

	/** 요청의 참석자 이름. 앞뒤 빈칸을 떼고, 빈 이름과 겹치는 이름은 뺀다. */
	private static List<String> names(Patch patch) {
		JsonNode node = patch.get("attendees");
		if (node == null || !node.isArray()) {
			throw Patch.invalid("attendees");
		}
		Set<String> names = new LinkedHashSet<>();
		for (JsonNode item : node) {
			if (!item.isString()) {
				throw Patch.invalid("attendees");
			}
			String name = item.asString().strip();
			if (!name.isEmpty()) {
				names.add(name);
			}
		}
		return new ArrayList<>(names);
	}

	private static <T> T required(T value, String field) {
		if (value == null) {
			throw Patch.invalid(field);
		}
		return value;
	}
}
