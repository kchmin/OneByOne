package io.github.kchmin.onebyone.meeting;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttException;
import io.github.kchmin.onebyone.stt.SttStatus;
import jakarta.annotation.PreDestroy;

/**
 * 회의 녹음. 브라우저가 녹음한 소리를 조각마다 받아 파일에 쓰고, 말 구간을 받아 적어 문장으로 남긴다.
 * 기존 앱의 rec:start, rec:audio, rec:speech, rec:stop과 같은 일을 한다. 한 번에 한 회의만 녹음한다.
 */
@Service
public class RecordingService {

	/** 받아 적은 문장을 알린다. (기존 앱의 onSegment) */
	public static final String SEGMENT_EVENT = "segment";
	/** 웹에서 녹음한 파일의 이름 앞머리. 회의를 지울 때 이 앞머리가 있는 파일만 함께 지운다. */
	public static final String FILE_PREFIX = "onebyone-meeting-";

	/**
	 * 브라우저가 이만큼 소식이 없으면(탭을 닫았거나 새로 고쳤다) 녹음을 서버가 마무리한다.
	 * 브라우저는 녹음 중에는 2초마다 소리 조각을, 일시정지 중에는 10초마다 빈 조각을 보낸다.
	 */
	static final long ABANDONED_MS = 45_000;

	private static final Logger log = LoggerFactory.getLogger(RecordingService.class);
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

	private final MeetingReader reader;
	private final JdbcTemplate jdbc;
	private final SettingsStore settings;
	private final SttEngine stt;
	private final EventHub hub;
	private final MinutesService minutes;
	private final FollowupService followup;

	private Session current;

	public RecordingService(MeetingReader reader, JdbcTemplate jdbc, SettingsStore settings, SttEngine stt,
			EventHub hub, MinutesService minutes, FollowupService followup) {
		this.minutes = minutes;
		this.followup = followup;
		this.reader = reader;
		this.jdbc = jdbc;
		this.settings = settings;
		this.stt = stt;
		this.hub = hub;
	}

	/** 녹음 한 번 */
	private static final class Session {
		final Integer meetingId;
		final Path audioPath;
		final OutputStream file;
		final String language;
		/** 말 조각을 보낸 순서대로 하나씩 받아 적는다. */
		final ExecutorService queue = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
		volatile long lastSeen = System.currentTimeMillis();

		Session(Integer meetingId, Path audioPath, OutputStream file, String language) {
			this.meetingId = meetingId;
			this.audioPath = audioPath;
			this.file = file;
			this.language = language;
		}
	}

	/** 지금 녹음하고 있는 회의의 번호 */
	public synchronized Optional<Integer> recordingMeetingId() {
		return Optional.ofNullable(current).map(session -> session.meetingId);
	}

	public synchronized void start(Integer id) {
		if (current != null) {
			throw new BadRequestException("이미 다른 회의를 녹음하고 있습니다.");
		}
		MeetingResponse meeting = reader.find(id).orElseThrow(() -> new NotFoundException("회의", id));
		if (meeting.hasAudio() || !meeting.segments().isEmpty()) {
			throw new BadRequestException("이미 녹음된 회의입니다. 새 회의를 만들어 녹음하세요.");
		}
		String language = settings.get().stt().language();
		Path audioPath;
		OutputStream file;
		try {
			Path dir = Path.of(settings.get().recordingsDir());
			Files.createDirectories(dir);
			audioPath = dir.resolve(FILE_PREFIX + id + "-" + LocalDateTime.now().format(STAMP) + ".webm");
			file = Files.newOutputStream(audioPath);
		} catch (IOException | InvalidPathException ex) {
			throw new BadRequestException("녹음 파일을 만들지 못했습니다. 설정의 녹음 파일 저장 폴더를 확인하세요.");
		}
		jdbc.update("""
				update meetings set status = 'recording', audio_path = ?, audio_duration_ms = null,
				       started_at = now(), ended_at = null, updated_at = now() where id = ?
				""", audioPath.toString(), id);
		current = new Session(id, audioPath, file, language);
		minutes.startLive(id);
		// 모델을 불러오는 것은 기다리지 않는다. 첫 발언은 준비가 끝난 뒤 처리된다.
		Thread.ofVirtual().start(() -> {
			try {
				stt.start(language);
			} catch (SttException ex) {
				// 상태와 이유는 엔진이 알렸다.
			}
		});
	}

	/** 녹음한 소리 조각을 파일에 이어 쓴다. 빈 조각은 "아직 녹음 중"이라는 신호다. 녹음 중인 회의가 아니면 버린다. */
	public synchronized void audio(Integer id, byte[] chunk) {
		Session session = current;
		if (session == null || !session.meetingId.equals(id)) {
			return;
		}
		session.lastSeen = System.currentTimeMillis();
		if (chunk == null || chunk.length == 0) {
			return;
		}
		try {
			session.file.write(chunk);
		} catch (IOException ex) {
			log.error("녹음 파일 쓰기 오류: {}", ex.getMessage());
		}
	}

	/** 말 구간 하나를 받아 적는다. 기다리지 않고 돌아오고, 받아 적은 문장은 segment 이벤트로 알린다. */
	public synchronized void speech(Integer id, int startMs, int endMs, byte[] pcm16) {
		Session session = current;
		if (session == null || !session.meetingId.equals(id)) {
			return;
		}
		session.lastSeen = System.currentTimeMillis();
		session.queue.execute(() -> {
			try {
				String text = stt.transcribe(pcm16, session.language);
				if (text.isEmpty()) {
					return;
				}
				hub.publish(SEGMENT_EVENT, addSegment(id, startMs, endMs, text));
			} catch (RuntimeException ex) {
				log.error("음성 인식 오류: {}", ex.getMessage());
				hub.publish(SttEngine.STATE_EVENT,
						Map.of("state", SttStatus.ERROR, "error", String.valueOf(ex.getMessage())));
			}
		});
	}

	/**
	 * 녹음을 끝낸다. 남은 말 조각을 다 받아 적을 때까지 기다린다.
	 *
	 * @param finalAudio 재생 길이 정보를 바로잡은 녹음 파일 전체. 없으면 조각으로 받은 파일을 그대로 둔다.
	 * @param durationMs 녹음 길이 (일시정지한 시간은 뺀 것)
	 */
	public MeetingResponse stop(Integer id, byte[] finalAudio, long durationMs) {
		Session session;
		synchronized (this) {
			session = current;
			if (session == null || !session.meetingId.equals(id)) {
				throw new BadRequestException("녹음 중인 회의가 아닙니다.");
			}
			current = null;
		}
		finish(session, finalAudio, durationMs);
		afterRecording(id);
		return reader.find(id).orElseThrow(() -> new NotFoundException("회의", id));
	}

	/** 브라우저가 사라진 녹음을 마무리한다. */
	@Scheduled(fixedDelay = 15_000)
	void closeAbandoned() {
		closeAbandoned(System.currentTimeMillis());
	}

	boolean closeAbandoned(long now) {
		Session session;
		synchronized (this) {
			session = current;
			if (session == null || now - session.lastSeen < ABANDONED_MS) {
				return false;
			}
			current = null;
		}
		log.warn("브라우저와 연결이 끊긴 녹음을 마무리합니다 (회의 {}).", session.meetingId);
		finish(session, null, null);
		hub.publish(MeetingController.CHANGED, Map.of("id", session.meetingId));
		afterRecording(session.meetingId);
		return true;
	}

	/** 서버가 꺼질 때 녹음 중이면 마무리한다. */
	@PreDestroy
	void shutdown() {
		Session session;
		synchronized (this) {
			session = current;
			current = null;
		}
		if (session != null) {
			finish(session, null, null);
		}
	}

	/** 녹음이 끝난 뒤의 일: 남은 발언까지 회의록에 반영하고, 이어서 할 일 등록 등을 한다. 기다리지 않는다. */
	private void afterRecording(Integer id) {
		Thread.ofVirtual().start(() -> {
			minutes.finish(id);
			followup.afterMeeting(id);
		});
	}

	private void finish(Session session, byte[] finalAudio, Long durationMs) {
		try {
			session.file.close();
			if (finalAudio != null && finalAudio.length > 0) {
				Files.write(session.audioPath, finalAudio);
			}
		} catch (IOException ex) {
			log.error("녹음 파일 저장 오류: {}", ex.getMessage());
		}
		// 남은 말 조각을 다 받아 적은 뒤에 끝낸다.
		CompletableFuture.runAsync(() -> {
		}, session.queue).join();
		session.queue.shutdown();
		jdbc.update("update meetings set status = 'done', audio_duration_ms = ?, ended_at = now(), updated_at = now() where id = ?",
				durationMs == null ? null : (int) Math.round((double) durationMs), session.meetingId);
	}

	private SegmentResponse addSegment(Integer meetingId, int startMs, int endMs, String text) {
		Integer id = jdbc.queryForObject(
				"insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, ?, ?, ?) returning id",
				Integer.class, meetingId, startMs, endMs, text);
		return new SegmentResponse(id, meetingId, startMs, endMs, text, null);
	}
}
