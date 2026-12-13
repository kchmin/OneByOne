package io.github.kchmin.onebyone.meeting;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.kchmin.onebyone.realtime.EventHub;
import jakarta.annotation.PreDestroy;

/**
 * 녹음에서 누가 말했는지 구분한다. 기존 앱의 diarize.ts를 옮겼다.
 * 음성 인식과 같은 방식으로, 서버가 엔진 폴더의 sherpa-onnx 실행 파일을 돌린다.
 */
@Service
public class DiarizeService {

	/** 목소리가 이만큼 다르면 다른 사람으로 본다. 기존 앱이 시험한 음성에서 한 명과 두 명을 모두 맞게 가른 값이다. */
	private static final String CLUSTER_THRESHOLD = "0.5";

	private static final Logger log = LoggerFactory.getLogger(DiarizeService.class);

	/** 프로그램을 실행한 결과. output은 표준 출력과 오류 출력을 합친 것 */
	record Result(int code, String output) {
	}

	/** 프로그램을 실행하고 끝날 때까지 기다린다. (테스트에서 바꿔 끼운다) */
	@FunctionalInterface
	interface Runner {
		Result run(List<String> command);
	}

	private final Path exe;
	private final Path segmentation;
	private final Path embedding;
	private final Path ffmpeg;
	private final Path tempDir;
	private final MeetingReader reader;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final EventHub hub;

	private final Map<Integer, MeetingJobState> states = new ConcurrentHashMap<>();
	/** 여러 회의는 차례로 처리한다. */
	private final ExecutorService queue = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
	private volatile Process running;
	private volatile boolean closed;
	private Runner runner = this::run;

	public DiarizeService(@Value("${onebyone.engine-dir}") String engineDir,
			@Value("${onebyone.data-dir}") String dataDir, MeetingReader reader, JdbcTemplate jdbc,
			TransactionTemplate transaction, EventHub hub) {
		Path root = Path.of(engineDir, "sherpa");
		this.exe = root.resolve("bin").resolve("bin").resolve("sherpa-onnx-offline-speaker-diarization.exe");
		this.segmentation = root.resolve("seg").resolve("model.onnx");
		this.embedding = root.resolve("models").resolve("embedding.onnx");
		this.ffmpeg = Path.of(engineDir, "ffmpeg", "ffmpeg.exe");
		this.tempDir = Path.of(dataDir, "tmp");
		this.reader = reader;
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.hub = hub;
	}

	void setRunner(Runner runner) {
		this.runner = runner;
	}

	/** 발언자 구분 엔진이 설치돼 있는지 */
	public boolean available() {
		return Stream.of(exe, segmentation, embedding, ffmpeg).allMatch(Files::isRegularFile);
	}

	public Optional<MeetingJobState> state(Integer meetingId) {
		return Optional.ofNullable(states.get(meetingId));
	}

	public boolean isRunning(Integer meetingId) {
		return state(meetingId).map(MeetingJobState::running).orElse(false);
	}

	private void set(Integer meetingId, boolean isRunning, String error) {
		MeetingJobState state = new MeetingJobState(meetingId, MeetingJobState.DIARIZE, isRunning, null, error);
		states.put(meetingId, state);
		hub.publish(MeetingJobState.EVENT, state);
	}

	/**
	 * 녹음에서 발언자를 구분한다. 여러 회의는 차례로 처리한다.
	 *
	 * @param count 인원수를 알면 그 수로 나눈다. 모르면 null(또는 0)
	 * @return 끝나면 완료되는 손잡이. 실패해도 예외 없이 완료되고, 이유는 상태에 남는다.
	 */
	public CompletableFuture<Void> enqueue(Integer meetingId, Integer count) {
		set(meetingId, true, null);
		return CompletableFuture.runAsync(() -> {
			if (closed) {
				return;
			}
			try {
				diarize(meetingId, count);
				set(meetingId, false, null);
				hub.publish(MeetingController.CHANGED, Map.of("id", meetingId));
			} catch (RuntimeException | IOException ex) {
				if (closed) {
					return;
				}
				log.error("발언자 구분 실패 (회의 {}): {}", meetingId, ex.getMessage());
				set(meetingId, false, String.valueOf(ex.getMessage()));
			}
		}, queue);
	}

	private void diarize(Integer meetingId, Integer count) throws IOException {
		if (!available()) {
			throw new IllegalStateException("발언자 구분 엔진이 없습니다. scripts/setup-engine.ps1을 먼저 실행하세요.");
		}
		Path audio = audioPath(meetingId);
		if (audio == null) {
			throw new IllegalStateException("녹음 파일이 없어 발언자를 구분할 수 없습니다.");
		}
		List<SegmentResponse> segments = reader.segments(meetingId);
		if (segments.isEmpty()) {
			return;
		}

		// 엔진이 읽을 수 있는 16kHz WAV로 바꾼다.
		Files.createDirectories(tempDir);
		Path wav = tempDir.resolve("diarize-" + meetingId + "-" + System.currentTimeMillis() + ".wav");
		try {
			Result converted = runner.run(List.of(ffmpeg.toString(), "-hide_banner", "-nostdin", "-y", "-i",
					audio.toString(), "-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", wav.toString()));
			if (converted.code() != 0 || !Files.exists(wav)) {
				throw new IllegalStateException("녹음 파일을 읽지 못했습니다. " + lastLine(converted.output()));
			}

			String threads = String.valueOf(Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() / 3)));
			int people = count != null && count > 0 ? Math.min(20, count) : 0;
			List<String> command = new ArrayList<>();
			command.add(exe.toString());
			command.add(people > 0 ? "--clustering.num-clusters=" + people
					: "--clustering.cluster-threshold=" + CLUSTER_THRESHOLD);
			command.add("--segmentation.num-threads=" + threads);
			command.add("--embedding.num-threads=" + threads);
			command.add("--segmentation.pyannote-model=" + segmentation);
			command.add("--embedding.model=" + embedding);
			command.add(wav.toString());
			Result result = runner.run(command);
			List<Diarization.Turn> turns = Diarization.parseTurns(result.output());
			if (result.code() != 0 && turns.isEmpty()) {
				throw new IllegalStateException(
						"발언자 구분 엔진 오류 (코드 " + result.code() + "). " + lastLine(result.output()));
			}
			setSegmentSpeakers(meetingId, Diarization.assignSpeakers(segments, turns));
		} finally {
			Files.deleteIfExists(wav);
		}
	}

	private Path audioPath(Integer meetingId) {
		String stored = jdbc.query("select audio_path from meetings where id = ?", (row, index) -> row.getString(1),
				meetingId).stream().filter(Objects::nonNull).findFirst().orElse(null);
		if (stored == null || stored.isBlank()) {
			return null;
		}
		try {
			Path path = Path.of(stored);
			return Files.isRegularFile(path) ? path : null;
		} catch (InvalidPathException ex) {
			return null;
		}
	}

	/** 발언마다 구분한 발언자 번호를 한꺼번에 기록한다. 번호가 새로 매겨지므로 붙여 둔 이름은 지운다. */
	private void setSegmentSpeakers(Integer meetingId, Map<Integer, Integer> speakers) {
		transaction.executeWithoutResult(status -> {
			jdbc.update("delete from meeting_speakers where meeting_id = ?", meetingId);
			jdbc.update("update transcript_segments set speaker = null where meeting_id = ?", meetingId);
			speakers.forEach((segmentId, speaker) -> {
				if (speaker != null) {
					jdbc.update("update transcript_segments set speaker = ? where id = ? and meeting_id = ?", speaker,
							segmentId, meetingId);
				}
			});
		});
	}

	private static String lastLine(String output) {
		String[] lines = output.strip().split("\\R");
		return lines[lines.length - 1];
	}

	private Result run(List<String> command) {
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
			running = process;
			try (InputStream stream = process.getInputStream()) {
				String output = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
				return new Result(process.waitFor(), output);
			} finally {
				running = null;
			}
		} catch (IOException ex) {
			return new Result(-1, String.valueOf(ex.getMessage()));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return new Result(-1, "처리를 멈췄습니다.");
		}
	}

	/** 서버가 꺼질 때 돌리던 엔진을 멈춘다. */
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
