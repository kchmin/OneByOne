package io.github.kchmin.onebyone.stt;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.github.kchmin.onebyone.realtime.EventHub;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 음성 인식 엔진(whisper.cpp의 whisper-server)을 이 서버가 직접 띄워서 쓴다. 기존 앱의 stt.ts와 같은 방식이다.
 * 엔진은 처음 쓸 때 시작하고(모델을 불러오는 데 시간이 걸린다) 서버가 꺼질 때 함께 끈다.
 */
@Component
public class SttEngine {

	/** 상태가 바뀌면 화면에 알린다. (기존 앱의 onSttState) */
	public static final String STATE_EVENT = "sttState";

	private static final Logger log = LoggerFactory.getLogger(SttEngine.class);
	private static final Duration START_TIMEOUT = Duration.ofSeconds(120);
	private static final Duration TRANSCRIBE_TIMEOUT = Duration.ofSeconds(120);
	private static final int LOG_KEEP = 4000;

	private final Path root;
	/** 띄운 엔진의 프로세스 번호를 적어 두는 파일 */
	private final Path pidFile;
	private final EventHub hub;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1500)).build();
	private final JsonMapper mapper = JsonMapper.builder().build();

	private Process process;
	private int port;
	private String language = "ko";
	/** 엔진을 시작하는 동안에도(오래 걸린다) 상태는 바로 읽을 수 있어야 한다. */
	private volatile SttStatus status = new SttStatus(SttStatus.STOPPED, null);
	private final StringBuffer output = new StringBuffer();

	public SttEngine(@Value("${onebyone.engine-dir}") String engineDir,
			@Value("${onebyone.data-dir}") String dataDir, EventHub hub) {
		this.root = Path.of(engineDir, "whisper");
		this.pidFile = Path.of(dataDir, "stt-engine.pid");
		this.hub = hub;
	}

	/**
	 * 지난번에 서버가 강제로 꺼져서 남은 엔진이 있으면 끈다. (정상으로 꺼질 때는 엔진도 함께 꺼진다.)
	 * 남은 엔진은 모델을 올린 채 메모리를 차지하고 있다.
	 */
	@PostConstruct
	void killLeftover() {
		try {
			if (!Files.exists(pidFile)) {
				return;
			}
			long pid = Long.parseLong(Files.readString(pidFile).strip());
			// 그 번호를 다른 프로그램이 쓰고 있을 수 있으므로 엔진이 맞는지 확인한다.
			ProcessHandle.of(pid)
					.filter(handle -> handle.info().command()
							.map(command -> command.toLowerCase().contains("whisper-server")).orElse(false))
					.ifPresent(handle -> {
						log.warn("지난번에 남은 음성 인식 엔진을 끕니다 (PID {}).", pid);
						handle.destroyForcibly();
					});
			Files.deleteIfExists(pidFile);
		} catch (IOException | NumberFormatException ex) {
			log.warn("남은 음성 인식 엔진을 확인하지 못했습니다: {}", ex.getMessage());
		}
	}

	public SttStatus status() {
		return status;
	}

	/**
	 * 엔진을 시작한다. 이미 같은 언어로 준비돼 있으면 아무것도 하지 않는다. 준비될 때까지 기다린다.
	 *
	 * @throws SttException 엔진이 없거나 시작하지 못했을 때
	 */
	public synchronized void start(String language) {
		if (process != null && process.isAlive() && SttStatus.READY.equals(status.state())
				&& this.language.equals(language)) {
			return;
		}
		this.language = language;
		kill();
		setStatus(SttStatus.STARTING, null);
		try {
			launch();
			setStatus(SttStatus.READY, null);
		} catch (SttException ex) {
			kill();
			setStatus(SttStatus.ERROR, ex.getMessage());
			throw ex;
		}
	}

	/**
	 * 소리 조각을 문장으로 바꾼다. 엔진이 준비돼 있지 않으면 먼저 시작한다.
	 *
	 * @param pcm16    16kHz, 한 채널, 16비트 PCM
	 * @param language 말하는 언어 (설정의 회의 언어)
	 * @return 받아 적은 글. 말이 없으면 빈 문자열
	 */
	public String transcribe(byte[] pcm16, String language) {
		int target;
		synchronized (this) {
			start(language);
			target = port;
		}
		String boundary = "----onebyone" + UUID.randomUUID().toString().replace("-", "");
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + target + "/inference"))
				.timeout(TRANSCRIBE_TIMEOUT).header("Content-Type", "multipart/form-data; boundary=" + boundary)
				.POST(HttpRequest.BodyPublishers.ofByteArray(form(boundary, Wav.fromPcm16(pcm16), language))).build();
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (response.statusCode() != 200) {
				throw new SttException("음성 인식 실패 (HTTP " + response.statusCode() + ")");
			}
			JsonNode json = mapper.readTree(response.body());
			if (json.path("error").isString()) {
				throw new SttException("음성 인식 실패: " + json.path("error").asString());
			}
			return Transcript.clean(json.path("text").asString(""));
		} catch (IOException ex) {
			throw new SttException("음성 인식 실패: " + ex.getMessage(), ex);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new SttException("음성 인식을 멈췄습니다.", ex);
		}
	}

	/** 엔진을 끈다. 서버가 꺼질 때도 불린다. */
	@PreDestroy
	public synchronized void stop() {
		kill();
		if (!SttStatus.STOPPED.equals(status.state())) {
			setStatus(SttStatus.STOPPED, null);
		}
	}

	private void launch() {
		Path exe = find(root.resolve("bin"), name -> name.equalsIgnoreCase("whisper-server.exe")
				|| name.equals("whisper-server")).orElse(null);
		Path model = find(root.resolve("models"), name -> name.startsWith("ggml-") && name.endsWith(".bin"))
				.orElse(null);
		if (exe == null || model == null) {
			throw new SttException(
					"음성 인식 엔진이 없습니다. scripts/setup-engine.ps1을 먼저 실행하세요. (" + root + ")");
		}
		port = freePort();
		output.setLength(0);
		int threads = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));
		Process started;
		try {
			started = new ProcessBuilder(List.of(exe.toString(), "-m", model.toString(), "-l", language, "--host",
					"127.0.0.1", "--port", String.valueOf(port), "-t", String.valueOf(threads), "-sns"))
					.directory(exe.getParent().toFile()).redirectErrorStream(true).start();
		} catch (IOException ex) {
			throw new SttException("음성 인식 엔진을 시작하지 못했습니다. " + ex.getMessage(), ex);
		}
		process = started;
		rememberPid(started.pid());
		Thread.ofVirtual().start(() -> collect(started));
		started.onExit().thenAccept(this::exited);

		long deadline = System.nanoTime() + START_TIMEOUT.toNanos();
		HttpRequest ping = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
				.timeout(Duration.ofMillis(1500)).GET().build();
		while (true) {
			if (!started.isAlive()) {
				throw new SttException("음성 인식 엔진을 시작하지 못했습니다.\n" + tail(600));
			}
			try {
				if (http.send(ping, HttpResponse.BodyHandlers.discarding()).statusCode() == 200) {
					return;
				}
			} catch (IOException ex) {
				// 아직 모델을 불러오는 중
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new SttException("음성 인식 엔진 시작을 멈췄습니다.", ex);
			}
			if (System.nanoTime() > deadline) {
				throw new SttException("음성 인식 엔진 시작 시간이 초과되었습니다.");
			}
			try {
				Thread.sleep(300);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new SttException("음성 인식 엔진 시작을 멈췄습니다.", ex);
			}
		}
	}

	/** 엔진이 스스로 꺼졌을 때 (우리가 끈 것이 아니면) 오류로 알린다. */
	private synchronized void exited(Process ended) {
		if (process != ended || SttStatus.STARTING.equals(status.state())) {
			return;
		}
		process = null;
		setStatus(SttStatus.ERROR, "음성 인식 엔진이 종료되었습니다 (코드 " + ended.exitValue() + ").");
	}

	private void kill() {
		Process running = process;
		process = null;
		if (running != null && running.isAlive()) {
			running.destroyForcibly();
		}
		if (running != null) {
			rememberPid(null);
		}
	}

	private void rememberPid(Long pid) {
		try {
			if (pid == null) {
				Files.deleteIfExists(pidFile);
			} else {
				Files.createDirectories(pidFile.getParent());
				Files.writeString(pidFile, String.valueOf(pid));
			}
		} catch (IOException ex) {
			log.warn("음성 인식 엔진의 프로세스 번호를 적지 못했습니다: {}", ex.getMessage());
		}
	}

	private void setStatus(String state, String error) {
		status = new SttStatus(state, error);
		if (error != null) {
			log.warn("음성 인식 엔진: {} ({})", state, error);
		} else {
			log.info("음성 인식 엔진: {}", state);
		}
		hub.publish(STATE_EVENT, error == null ? Map.of("state", state) : Map.of("state", state, "error", error));
	}

	/** 엔진이 찍는 글의 끝부분을 남겨 둔다. 시작하지 못했을 때 이유를 보여 주는 데 쓴다. */
	private void collect(Process running) {
		try (InputStream in = running.getInputStream()) {
			byte[] buffer = new byte[2048];
			int read;
			while ((read = in.read(buffer)) >= 0) {
				output.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
				if (output.length() > LOG_KEEP) {
					output.delete(0, output.length() - LOG_KEEP);
				}
			}
		} catch (IOException ex) {
			// 엔진이 꺼졌다.
		}
	}

	private String tail(int length) {
		String text = output.toString();
		return text.substring(Math.max(0, text.length() - length));
	}

	private static Optional<Path> find(Path dir, Predicate<String> match) {
		if (!Files.isDirectory(dir)) {
			return Optional.empty();
		}
		try (Stream<Path> files = Files.walk(dir)) {
			return files.filter(Files::isRegularFile).filter(file -> match.test(file.getFileName().toString())).sorted()
					.findFirst();
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static int freePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		} catch (IOException ex) {
			throw new SttException("음성 인식 엔진이 쓸 포트를 찾지 못했습니다.", ex);
		}
	}

	private static byte[] form(String boundary, byte[] wav, String language) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(wav.length + 600);
		out.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n"
				+ "Content-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
		out.writeBytes(wav);
		out.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
		for (Map.Entry<String, String> field : List.of(Map.entry("response_format", "json"),
				Map.entry("temperature", "0.0"), Map.entry("language", language))) {
			out.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field.getKey()
					+ "\"\r\n\r\n" + field.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
		}
		out.writeBytes(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
		return out.toByteArray();
	}
}
