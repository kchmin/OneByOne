package io.github.kchmin.onebyone.meeting;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/**
 * 회의 API. 기존 앱의 listMeetings, getMeeting, createMeeting, updateMeeting, deleteMeeting, listPeople, readAudio를 대신한다.
 */
@RestController
public class MeetingController {

	/** 회의가 바뀌면 그 회의의 번호를 알린다. (기존 앱의 onMeetingChanged) */
	public static final String CHANGED = "meetingChanged";
	private static final String TASKS_CHANGED = "tasksChanged";

	private final MeetingService service;
	private final EventHub hub;

	public MeetingController(MeetingService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	/** @param query 찾을 말 (제목, 장소, 참석자, 회의록, 발언). 없으면 모두 */
	@GetMapping("/api/meetings")
	public List<MeetingSummaryResponse> list(@RequestParam(name = "q", required = false) String query) {
		return service.list(query);
	}

	@GetMapping("/api/meetings/{id}")
	public MeetingResponse get(@PathVariable Integer id) {
		return service.get(id);
	}

	@PostMapping("/api/meetings")
	@ResponseStatus(HttpStatus.CREATED)
	public MeetingResponse create(@RequestBody(required = false) JsonNode body) {
		MeetingResponse meeting = service.create(new Patch(body));
		hub.publish(CHANGED, Map.of("id", meeting.id()));
		return meeting;
	}

	@PatchMapping("/api/meetings/{id}")
	public MeetingResponse update(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		MeetingResponse meeting = service.update(id, new Patch(body));
		hub.publish(CHANGED, Map.of("id", id));
		return meeting;
	}

	@DeleteMapping("/api/meetings/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
		hub.publish(CHANGED, Map.of("id", id));
		// 이 회의에서 나온 할 일은 남고 회의와의 연결만 풀린다.
		hub.publish(TASKS_CHANGED, Map.of());
	}

	/** 녹음 파일. 브라우저가 듣는 위치를 옮길 수 있게 범위 요청을 받는다. */
	@GetMapping("/api/meetings/{id}/audio")
	public ResponseEntity<Resource> audio(@PathVariable Integer id) throws IOException {
		Path path = service.audio(id);
		String type = Files.probeContentType(path);
		return ResponseEntity.ok().header(HttpHeaders.ACCEPT_RANGES, "bytes")
				.header("X-Content-Type-Options", "nosniff")
				.contentType(type != null && (type.startsWith("audio/") || type.startsWith("video/"))
						? MediaType.parseMediaType(type)
						: MediaType.parseMediaType("audio/webm"))
				.body(new FileSystemResource(path));
	}

	/** 참석자로 쓴 적이 있는 이름 (자동 완성에 쓴다) */
	@GetMapping("/api/people")
	public List<String> people() {
		return service.people();
	}
}
