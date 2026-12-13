package io.github.kchmin.onebyone.meeting;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/**
 * 회의에 딸린 작업: 발언자 구분과 이름 붙이기, 결과 메일 초안.
 * 기존 앱의 diarize, renameSpeaker, writeFollowupMail, saveFollowupMail, getMeetingJobs를 대신한다.
 */
@RestController
public class MeetingJobController {

	private final DiarizeService diarizer;
	private final MailService mail;
	private final MeetingReader reader;
	private final RecordingService recording;
	private final ImportService importer;
	private final JdbcTemplate jdbc;
	private final EventHub hub;

	public MeetingJobController(DiarizeService diarizer, MailService mail, MeetingReader reader, RecordingService recording,
			ImportService importer, JdbcTemplate jdbc, EventHub hub) {
		this.diarizer = diarizer;
		this.mail = mail;
		this.reader = reader;
		this.recording = recording;
		this.importer = importer;
		this.jdbc = jdbc;
		this.hub = hub;
	}

	/** 이 회의에서 돌고 있거나 돌았던 작업의 상태. 서버가 켜진 뒤로 한 적이 없으면 비어 있다. */
	@GetMapping("/api/meetings/{id}/jobs")
	public List<MeetingJobState> jobs(@PathVariable Integer id) {
		return Stream.concat(diarizer.state(id).stream(), mail.state(id).stream()).toList();
	}

	/**
	 * 녹음에서 발언자를 구분한다. 기다리지 않고 돌아오고, 진행 상태는 meetingJob 이벤트로 알린다.
	 * 붙여 둔 이름은 지워지고 번호가 새로 매겨진다.
	 *
	 * @param count 인원수를 알면 그 수로 나눈다.
	 */
	@PostMapping("/api/meetings/{id}/diarize")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void diarize(@PathVariable Integer id, @RequestParam(required = false) Integer count) {
		if (recording.recordingMeetingId().filter(id::equals).isPresent()) {
			throw new BadRequestException("녹음 중에는 발언자를 구분할 수 없습니다.");
		}
		if (importer.isBusy(id)) {
			throw new BadRequestException("녹음 파일을 처리하는 중에는 발언자를 구분할 수 없습니다.");
		}
		if (count != null && (count < 0 || count > 20)) {
			throw new BadRequestException("인원수는 1명에서 20명 사이로 정합니다.");
		}
		find(id);
		if (diarizer.isRunning(id)) {
			return;
		}
		diarizer.enqueue(id, count);
	}

	/** 발언자 번호에 이름을 붙인다. 빈 이름이면 이름을 지운다. */
	@PutMapping("/api/meetings/{id}/speakers/{speaker}")
	public MeetingResponse renameSpeaker(@PathVariable Integer id, @PathVariable int speaker,
			@RequestBody(required = false) JsonNode body) {
		find(id);
		String name = Optional.ofNullable(new Patch(body).text("name")).orElse("").strip();
		if (name.isEmpty()) {
			jdbc.update("delete from meeting_speakers where meeting_id = ? and speaker = ?", id, speaker);
		} else {
			jdbc.update("""
					insert into meeting_speakers (meeting_id, speaker, name) values (?, ?, ?)
					on conflict (meeting_id, speaker) do update set name = excluded.name
					""", id, speaker, name);
		}
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
		return find(id);
	}

	/**
	 * 지금 회의록으로 회의 결과 메일 초안을 쓴다. 기다리지 않고 돌아오고, 쓰는 중인 글은 meetingJob 이벤트로 알린다.
	 * 회의록이 없으면 그 이유가 상태에 남는다.
	 */
	@PostMapping("/api/meetings/{id}/mail")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void writeMail(@PathVariable Integer id) {
		find(id);
		mail.start(id);
	}

	/** 고친 메일 초안을 저장한다. */
	@PutMapping("/api/meetings/{id}/mail")
	public MeetingResponse saveMail(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		find(id);
		if (mail.isRunning(id)) {
			throw new BadRequestException("메일 초안을 쓰는 중에는 저장할 수 없습니다.");
		}
		mail.save(id, Optional.ofNullable(new Patch(body).text("text")).orElse(""));
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
		return find(id);
	}

	private MeetingResponse find(Integer id) {
		return reader.find(id).orElseThrow(() -> new NotFoundException("회의", id));
	}
}
