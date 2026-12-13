package io.github.kchmin.onebyone.meeting;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.Segmenter;
import io.github.kchmin.onebyone.stt.SttEngine;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * 올린 녹음 파일을 읽어 발언 기록과 회의록을 만든다. 여러 파일은 차례로 처리한다. 기존 앱의 importer.ts를 옮겼다.
 * 올린 원본은 처리하는 동안만 데이터 폴더의 imports에 두고, 재생용으로 바꾼 파일을 녹음 폴더에 남긴다.
 */
@Service
public class ImportService {

	/** 처리 상태가 바뀌면 알린다. (기존 앱의 onImport) */
	public static final String STATE_EVENT = "import";

	private static final Logger log = LoggerFactory.getLogger(ImportService.class);
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
	private static final Pattern DURATION = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+(?:\\.\\d+)?)");
	private static final int LOG_TAIL = 4000;

	private final Path ffmpeg;
	private final Path uploads;
	private final JdbcTemplate jdbc;
	private final SettingsStore settings;
	private final SttEngine stt;
	private final EventHub hub;
	private final MinutesService minutes;
	private final FollowupService followup;

	private final Map<Integer, ImportState> states = new ConcurrentHashMap<>();
	/** 파일을 올린 순서대로 하나씩 처리한다. */
	private final ExecutorService queue = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
	private volatile Process running;
	private volatile boolean closed;

	public ImportService(@Value("${onebyone.engine-dir}") String engineDir,
			@Value("${onebyone.data-dir}") String dataDir, JdbcTemplate jdbc, SettingsStore settings, SttEngine stt,
			EventHub hub, MinutesService minutes, FollowupService followup) {
		this.minutes = minutes;
		this.followup = followup;
		this.ffmpeg = Path.of(engineDir, "ffmpeg", "ffmpeg.exe");
		this.uploads = Path.of(dataDir, "imports");
		this.jdbc = jdbc;
		this.settings = settings;
		this.stt = stt;
		this.hub = hub;
	}

	/** 지난번에 처리하다 남은 원본을 지운다. (서버가 처리 도중에 꺼진 경우) */
	@PostConstruct
	void clearLeftover() {
		if (!Files.isDirectory(uploads)) {
			return;
		}
		try (Stream<Path> files = Files.list(uploads)) {
			files.forEach(file -> {
				try {
					Files.deleteIfExists(file);
				} catch (IOException ex) {
					// 다음에 다시 지운다.
				}
			});
		} catch (IOException ex) {
			// 폴더를 읽지 못해도 가져오기에는 지장이 없다.
		}
	}

	public Optional<ImportState> state(Integer meetingId) {
		return Optional.ofNullable(states.get(meetingId));
	}

	/** 이 회의의 녹음 파일을 처리하고 있는지 (기다리는 중 포함) */
	public boolean isBusy(Integer meetingId) {
		ImportState state = states.get(meetingId);
		return state != null && state.isBusy();
	}

	/**
	 * 올린 파일로 회의를 만들고 처리할 차례에 넣는다.
	 *
	 * @param name          파일 이름. 확장자를 뺀 것이 회의 제목이 된다.
	 * @param recordedUntil 파일의 수정 시각. 녹음이 끝난 시각으로 본다. 없으면 지금
	 * @param body          파일 내용
	 * @return 만든 회의의 번호
	 */
	public Integer accept(String name, Instant recordedUntil, InputStream body) {
		Path source;
		Path dir;
		try {
			Files.createDirectories(uploads);
			source = uploads.resolve("upload-" + UUID.randomUUID());
			Files.copy(body, source);
			if (Files.size(source) == 0) {
				Files.deleteIfExists(source);
				throw new BadRequestException("빈 파일입니다.");
			}
		} catch (IOException ex) {
			throw new BadRequestException("파일을 받지 못했습니다. " + ex.getMessage());
		}
		try {
			dir = Path.of(settings.get().recordingsDir());
			Files.createDirectories(dir);
		} catch (IOException | InvalidPathException ex) {
			delete(source);
			throw new BadRequestException("녹음 파일을 둘 폴더를 만들지 못했습니다. 설정의 녹음 파일 저장 폴더를 확인하세요.");
		}
		Instant modified = recordedUntil == null ? Instant.now() : recordedUntil;
		Integer id = jdbc.queryForObject(
				"insert into meetings (title, place, location, started_at) values (?, '', '', ?) returning id",
				Integer.class, title(name), OffsetDateTime.ofInstant(modified, ZoneOffset.UTC));
		// 원본은 처리한 뒤 지우고, 재생용으로 변환한 파일을 녹음 폴더에 둔다.
		Path target = dir.resolve(RecordingService.FILE_PREFIX + id + "-" + LocalDateTime.now().format(STAMP) + ".webm");
		jdbc.update("update meetings set audio_path = ?, status = 'done', updated_at = now() where id = ?",
				target.toString(), id);
		set(new ImportState(id, ImportState.WAITING, 0, null));
		queue.execute(() -> process(id, source, target, modified));
		return id;
	}

	/** 파일 이름에서 폴더와 확장자를 뺀다. */
	static String title(String name) {
		String base = name == null ? "" : name.strip();
		base = base.substring(Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\')) + 1);
		int dot = base.lastIndexOf('.');
		if (dot > 0) {
			base = base.substring(0, dot);
		}
		return base.isBlank() ? "가져온 녹음" : base.strip();
	}

	private void process(Integer id, Path source, Path target, Instant recordedUntil) {
		if (closed) {
			return;
		}
		try {
			double durationMs = transcribe(id, source, target);
			// 녹음 길이를 적고, 녹음이 끝난 시각에서 거꾸로 계산해 회의 시작 시각을 맞춘다.
			jdbc.update("""
					update meetings set audio_duration_ms = ?::integer, ended_at = ?::timestamptz,
					       started_at = ?::timestamptz - (?::integer * interval '1 millisecond'), updated_at = now()
					 where id = ?
					""", Math.round(durationMs), at(recordedUntil), at(recordedUntil), Math.round(durationMs), id);
			hub.publish(MeetingController.CHANGED, Map.of("id", id));
			set(new ImportState(id, ImportState.SUMMARIZING, 1, null));
			// 회의록을 다 쓴 뒤에 다음 파일로 넘어간다. 회의록을 쓰지 못해도(이유는 회의록 상태에 남는다) 가져오기는 끝난 것이다.
			minutes.finish(id);
			set(new ImportState(id, ImportState.DONE, 1, null));
			// 할 일 등록 등은 뒤에서 이어서 한다. 다음 파일은 기다리지 않고 시작한다.
			Thread.ofVirtual().start(() -> followup.afterMeeting(id));
		} catch (RuntimeException | IOException ex) {
			if (closed) {
				return;
			}
			log.error("녹음 파일 가져오기 실패 (회의 {}): {}", id, ex.getMessage());
			dropEmptyAudio(id, target);
			set(new ImportState(id, ImportState.ERROR, 0, String.valueOf(ex.getMessage())));
		} finally {
			delete(source);
		}
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
	}

	/** 재생용 파일이 만들어지지 않았으면 녹음이 없는 회의로 둔다. (없는 파일을 들으려다 오류가 나지 않게) */
	private void dropEmptyAudio(Integer id, Path target) {
		try {
			if (Files.exists(target) && Files.size(target) > 0) {
				return;
			}
			Files.deleteIfExists(target);
		} catch (IOException ex) {
			return;
		}
		jdbc.update("update meetings set audio_path = null, updated_at = now() where id = ?", id);
	}

	private static OffsetDateTime at(Instant instant) {
		return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

	/** @return 녹음 길이(ms) */
	private double transcribe(Integer id, Path source, Path target) throws IOException {
		if (!Files.isRegularFile(ffmpeg)) {
			throw new IllegalStateException("변환 도구(ffmpeg)가 없습니다. scripts/setup-engine.ps1을 먼저 실행하세요.");
		}
		String language = settings.get().stt().language();
		stt.start(language);

		// 출력 1: 재생용 파일(webm/opus). 출력 2: 음성 인식용 16kHz PCM (작게 녹음된 파일도 인식되도록 음량을 고르게 한다).
		Process process = new ProcessBuilder(ffmpeg.toString(), "-hide_banner", "-nostdin", "-y", "-i",
				source.toString(), "-map", "0:a:0", "-vn", "-ac", "1", "-c:a", "libopus", "-b:a", "48k", "-f", "webm",
				target.toString(), "-map", "0:a:0", "-vn", "-ac", "1", "-ar", String.valueOf(Segmenter.SAMPLE_RATE),
				"-af", "speechnorm=e=12.5:r=0.0001:l=1", "-f", "s16le", "pipe:1").start();
		running = process;
		StringBuffer output = new StringBuffer();
		double[] totalSeconds = { 0 };
		Thread errors = Thread.ofVirtual().start(() -> {
			try (InputStream stream = process.getErrorStream()) {
				byte[] buffer = new byte[4096];
				for (int n = stream.read(buffer); n >= 0; n = stream.read(buffer)) {
					output.append(new String(buffer, 0, n, StandardCharsets.UTF_8));
					if (output.length() > LOG_TAIL) {
						output.delete(0, output.length() - LOG_TAIL);
					}
					if (totalSeconds[0] == 0) {
						Matcher m = DURATION.matcher(output);
						if (m.find()) {
							totalSeconds[0] = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60
									+ Double.parseDouble(m.group(3));
						}
					}
				}
			} catch (IOException ex) {
				// 프로세스가 끝났다.
			}
		});

		record Speech(double startMs, double endMs, byte[] pcm) {
		}
		ArrayDeque<Speech> pending = new ArrayDeque<>();
		// 파일은 실제 시간이 아니라 읽은 분량으로 시각을 잰다.
		Segmenter[] holder = new Segmenter[1];
		Segmenter segmenter = new Segmenter(() -> holder[0].samples() * 1000.0 / Segmenter.SAMPLE_RATE,
				(startMs, endMs, pcm) -> pending.add(new Speech(startMs, endMs, pcm)));
		holder[0] = segmenter;
		Runnable drain = () -> {
			for (Speech speech = pending.poll(); speech != null; speech = pending.poll()) {
				String text = stt.transcribe(speech.pcm(), language);
				if (!text.isEmpty()) {
					int startMs = (int) Math.round(speech.startMs());
					int endMs = (int) Math.round(speech.endMs());
					Integer segmentId = jdbc.queryForObject(
							"insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, ?, ?, ?) returning id",
							Integer.class, id, startMs, endMs, text);
					hub.publish(RecordingService.SEGMENT_EVENT,
							new SegmentResponse(segmentId, id, startMs, endMs, text, null));
				}
			}
		};

		long lastReport = 0;
		try (InputStream stream = process.getInputStream()) {
			// 음성 인식이 끝나야 다음 분량을 읽으므로, 긴 파일도 메모리에 쌓이지 않는다.
			byte[] buffer = new byte[65536];
			float[] block = new float[buffer.length / 2];
			int carried = 0;
			for (int n = stream.read(buffer, carried, buffer.length - carried); n >= 0; n = stream.read(buffer, carried,
					buffer.length - carried)) {
				int length = carried + n;
				int count = length >> 1;
				for (int i = 0; i < count; i++) {
					block[i] = (short) ((buffer[i * 2] & 0xff) | (buffer[i * 2 + 1] << 8)) / 32768f;
				}
				// 홀수 바이트로 끊겼으면 남은 한 바이트는 다음 분량 앞에 붙인다.
				carried = length & 1;
				if (carried == 1) {
					buffer[0] = buffer[length - 1];
				}
				segmenter.push(block, count);
				drain.run();
				long now = System.currentTimeMillis();
				if (now - lastReport > 500) {
					lastReport = now;
					double seconds = segmenter.samples() / (double) Segmenter.SAMPLE_RATE;
					set(new ImportState(id, ImportState.TRANSCRIBING,
							totalSeconds[0] > 0 ? Math.min(0.99, seconds / totalSeconds[0]) : 0, null));
				}
			}
			segmenter.flush();
			drain.run();
		} catch (RuntimeException | IOException ex) {
			process.destroyForcibly();
			throw ex;
		} finally {
			running = null;
		}
		int code;
		try {
			code = process.waitFor();
			errors.join(2000);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			process.destroyForcibly();
			throw new IllegalStateException("처리를 멈췄습니다.");
		}
		if (segmenter.samples() == 0) {
			String[] lines = output.toString().strip().split("\\R");
			throw new IllegalStateException("소리를 읽을 수 없는 파일입니다. " + lines[lines.length - 1]);
		}
		if (code != 0) {
			String tail = output.toString();
			log.error("ffmpeg 종료 코드 {}: {}", code, tail.substring(Math.max(0, tail.length() - 300)));
		}
		return segmenter.samples() * 1000.0 / Segmenter.SAMPLE_RATE;
	}

	private void set(ImportState state) {
		states.put(state.meetingId(), state);
		hub.publish(STATE_EVENT, state);
	}

	private static void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException ex) {
			// 다음에 서버를 시작할 때 지운다.
		}
	}

	/** 서버가 꺼질 때 변환하던 것을 멈춘다. */
	@PreDestroy
	void shutdown() {
		closed = true;
		queue.shutdownNow();
		Process process = running;
		if (process != null) {
			process.destroyForcibly();
		}
	}
}
