package io.github.kchmin.onebyone.meeting;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.realtime.EventHub;

/** 회의록 작성. 기존 앱의 regenerateMinutes, getMinutesState, exportMinutes를 대신한다. */
@RestController
public class MinutesController {

	private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
	/** 기존 앱의 toLocaleTimeString('ko-KR')과 같은 모양: 오후 4:14:05 */
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("a h:mm:ss", Locale.KOREAN);

	private final MinutesService minutes;
	private final MeetingReader reader;
	private final RecordingService recording;
	private final ImportService importer;
	private final MeetingTaskService meetingTasks;
	private final EventHub hub;

	public MinutesController(MinutesService minutes, MeetingReader reader, RecordingService recording,
			ImportService importer, MeetingTaskService meetingTasks, EventHub hub) {
		this.meetingTasks = meetingTasks;
		this.hub = hub;
		this.minutes = minutes;
		this.reader = reader;
		this.recording = recording;
		this.importer = importer;
	}

	/** 회의록을 쓰는 상태. 이 서버가 켜진 뒤로 쓴 적이 없으면 비어 있다. */
	@GetMapping("/api/meetings/{id}/minutes")
	public MinutesState state(@PathVariable Integer id) {
		return minutes.state(id).orElse(null);
	}

	/** 발언 기록 전체로 회의록을 처음부터 다시 만든다. 기다리지 않고 돌아오고, 쓰는 글은 minutes 이벤트로 알린다. */
	@PostMapping("/api/meetings/{id}/minutes/regenerate")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void regenerate(@PathVariable Integer id) {
		if (recording.recordingMeetingId().filter(id::equals).isPresent()) {
			throw new BadRequestException("녹음 중에는 다시 생성할 수 없습니다.");
		}
		if (importer.isBusy(id)) {
			throw new BadRequestException("녹음 파일을 처리하는 중에는 다시 생성할 수 없습니다.");
		}
		reader.find(id).orElseThrow(() -> new NotFoundException("회의", id));
		Thread.ofVirtual().start(() -> minutes.regenerate(id));
	}

	/** 회의록의 "할 일" 항목을 할 일로 등록한다. 이미 등록한 것은 건너뛴다. 새로 등록한 개수를 돌려준다. */
	@PostMapping("/api/meetings/{id}/tasks/import")
	public Map<String, Integer> importTasks(@PathVariable Integer id) {
		int added = meetingTasks.importTasks(id);
		if (added > 0) {
			hub.publish("tasksChanged", Map.of());
		}
		return Map.of("added", added);
	}

	/** 회의 정보, 회의록, 발언 기록을 Markdown 파일 하나로 내려받는다. */
	@GetMapping("/api/meetings/{id}/minutes/export")
	public ResponseEntity<byte[]> export(@PathVariable Integer id) {
		MeetingResponse meeting = reader.find(id).orElseThrow(() -> new NotFoundException("회의", id));
		String safeTitle = meeting.title().replaceAll("[\\\\/:*?\"<>|]", "_");
		String name = FILE_DATE.format(local(meeting.startedAt())) + "_"
				+ safeTitle.substring(0, Math.min(60, safeTitle.length())) + ".md";
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
				.contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
				.body(markdown(meeting).getBytes(StandardCharsets.UTF_8));
	}

	static String markdown(MeetingResponse meeting) {
		List<String> lines = new ArrayList<>();
		lines.add("# " + meeting.title());
		lines.add("");
		lines.add("- 일시: " + MinutesService.localDateTime(meeting.startedAt())
				+ (meeting.endedAt() == null ? "" : " ~ " + TIME.format(local(meeting.endedAt()))));
		lines.add("- 장소: " + (meeting.place().isEmpty() ? "-" : meeting.place()));
		lines.add("- 위치: " + (meeting.location().isEmpty() ? "-" : meeting.location()));
		lines.add("- 참석자: " + (meeting.attendees().isEmpty() ? "-" : String.join(", ", meeting.attendees())));
		lines.add("");
		lines.add(meeting.minutes().isBlank() ? "(회의록 없음)" : meeting.minutes().strip());
		lines.add("");
		lines.add("---");
		lines.add("");
		lines.add("## 발언 기록");
		lines.add("");
		for (SegmentResponse segment : meeting.segments()) {
			lines.add("- " + MinutesService.line(meeting, segment));
		}
		lines.add("");
		return String.join("\n", lines);
	}

	private static java.time.ZonedDateTime local(Instant instant) {
		return instant.atZone(ZoneId.systemDefault());
	}
}
