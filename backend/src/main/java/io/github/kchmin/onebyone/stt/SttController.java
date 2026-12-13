package io.github.kchmin.onebyone.stt;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.settings.SettingsStore;

/** 음성 인식 API. 엔진의 상태는 /api/status에 들어 있고, 바뀌면 sttState 이벤트로 알린다. */
@RestController
public class SttController {

	/** 한 번에 받는 소리 조각의 최대 길이 (16kHz 16비트로 5분) */
	private static final int MAX_BYTES = Wav.SAMPLE_RATE * 2 * 300;

	private final SttEngine engine;
	private final SettingsStore settings;

	public SttController(SttEngine engine, SettingsStore settings) {
		this.engine = engine;
		this.settings = settings;
	}

	/** @param text 받아 적은 글. 말이 없으면 빈 문자열 */
	public record TranscribeResponse(String text) {
	}

	/**
	 * 엔진을 미리 시작해 둔다. 모델을 불러오는 데 시간이 걸리므로 기다리지 않고 바로 돌아온다.
	 * 준비되면 sttState 이벤트로 알린다.
	 */
	@PostMapping("/api/stt/start")
	public SttStatus start() {
		String language = settings.get().stt().language();
		Thread.ofVirtual().start(() -> {
			try {
				engine.start(language);
			} catch (SttException ex) {
				// 상태(error)와 이유는 엔진이 이미 알렸다.
			}
		});
		return engine.status();
	}

	/** 소리 조각(16kHz, 한 채널, 16비트 PCM)을 문장으로 바꾼다. */
	@PostMapping(path = "/api/stt/transcribe", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
	public TranscribeResponse transcribe(@RequestBody byte[] pcm16) {
		if (pcm16.length == 0 || pcm16.length % 2 != 0) {
			throw new BadRequestException("소리 조각이 올바르지 않습니다.");
		}
		if (pcm16.length > MAX_BYTES) {
			throw new BadRequestException("소리 조각이 너무 깁니다. (5분까지)");
		}
		return new TranscribeResponse(engine.transcribe(pcm16, settings.get().stt().language()));
	}
}
