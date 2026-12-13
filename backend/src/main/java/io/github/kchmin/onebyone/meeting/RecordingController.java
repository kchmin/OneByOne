package io.github.kchmin.onebyone.meeting;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.realtime.EventHub;

/** 녹음 API. 기존 앱의 recStart, recAudioChunk, recSpeech, recStop을 대신한다. 소리는 application/octet-stream으로 보낸다. */
@RestController
public class RecordingController {

	private final RecordingService service;
	private final EventHub hub;

	public RecordingController(RecordingService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@PostMapping("/api/meetings/{id}/recording/start")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void start(@PathVariable Integer id) {
		service.start(id);
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
	}

	/** 녹음한 소리 조각 (webm). 보낸 순서대로 파일에 이어 쓴다. 빈 조각은 아직 녹음 중이라는 신호다. */
	@PostMapping("/api/meetings/{id}/recording/audio")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void audio(@PathVariable Integer id, @RequestBody(required = false) byte[] chunk) {
		service.audio(id, chunk);
	}

	/**
	 * 말 구간 하나 (16kHz 한 채널 16비트 PCM). 받아 적은 문장은 segment 이벤트로 온다.
	 *
	 * @param startMs 녹음에서 이 말이 시작한 위치
	 * @param endMs   끝난 위치
	 */
	@PostMapping("/api/meetings/{id}/recording/speech")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void speech(@PathVariable Integer id, @RequestParam int startMs, @RequestParam int endMs,
			@RequestBody byte[] pcm16) {
		if (pcm16.length == 0 || pcm16.length % 2 != 0 || startMs < 0 || endMs < startMs) {
			throw new BadRequestException("말 조각이 올바르지 않습니다.");
		}
		service.speech(id, startMs, endMs, pcm16);
	}

	/**
	 * 녹음을 끝낸다. 남은 말을 다 받아 적은 뒤 회의를 돌려준다.
	 *
	 * @param durationMs 녹음 길이
	 * @param finalAudio 재생 길이 정보를 바로잡은 녹음 파일 전체 (없어도 된다)
	 */
	@PostMapping("/api/meetings/{id}/recording/stop")
	public MeetingResponse stop(@PathVariable Integer id, @RequestParam long durationMs,
			@RequestBody(required = false) byte[] finalAudio) {
		if (durationMs < 0) {
			throw new BadRequestException("녹음 길이가 올바르지 않습니다.");
		}
		MeetingResponse meeting = service.stop(id, finalAudio, durationMs);
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
		return meeting;
	}
}
