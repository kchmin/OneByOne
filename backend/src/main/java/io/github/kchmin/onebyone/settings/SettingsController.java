package io.github.kchmin.onebyone.settings;

import java.net.URI;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.meeting.RecordingService;
import io.github.kchmin.onebyone.realtime.EventHub;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 설정과 시스템 상태. 기존 앱의 status, getConfig, setConfig를 대신한다. */
@RestController
@RequestMapping("/api")
public class SettingsController {

	/** 설정이 바뀌면 알린다. */
	public static final String CHANGED = "configChanged";
	private static final Set<String> PROVIDERS = Set.of(AppSettings.PROVIDER_OLLAMA, AppSettings.PROVIDER_CLAUDE);
	private static final Set<String> LANGUAGES = Set.of("ko", "en", "ja", "zh", "auto");

	private final SettingsStore store;
	private final StatusService statusService;
	private final RecordingService recording;
	private final EventHub hub;
	private final String datasourceUrl;
	private final String datasourceUser;

	public SettingsController(SettingsStore store, StatusService statusService, RecordingService recording,
			EventHub hub, @Value("${spring.datasource.url}") String datasourceUrl,
			@Value("${spring.datasource.username}") String datasourceUser) {
		this.store = store;
		this.hub = hub;
		this.recording = recording;
		this.statusService = statusService;
		this.datasourceUrl = datasourceUrl;
		this.datasourceUser = datasourceUser;
	}

	/** 화면에 보여 주는 DB 접속 정보. 비밀번호는 없다. 서버를 시작할 때 정해지며 화면에서 바꿀 수 없다. */
	public record DbInfo(String host, int port, String user, String database) {
	}

	public record AiView(String provider, String claudeModel, String claudeKey, boolean hasClaudeKey) {
	}

	public record ConfigResponse(DbInfo db, AppSettings.Ollama ollama, AiView ai, AppSettings.Stt stt,
			String recordingsDir, AppSettings.After after) {
	}

	public record OllamaRequest(@NotBlank String url, @NotNull String model) {
	}

	/** @param claudeKey 새 키를 넣을 때만 값을 준다. 비어 있으면 저장된 키를 그대로 둔다. */
	public record AiRequest(@NotBlank String provider, @NotBlank String claudeModel, String claudeKey) {
	}

	public record SttRequest(@NotBlank String language) {
	}

	public record ConfigRequest(@NotNull @Valid OllamaRequest ollama, @NotNull @Valid AiRequest ai,
			@NotNull @Valid SttRequest stt, @NotBlank String recordingsDir, @NotNull AppSettings.After after) {
	}

	@GetMapping("/status")
	public SystemStatus status() {
		return statusService.status();
	}

	@GetMapping("/config")
	public ConfigResponse getConfig() {
		AppSettings current = store.get();
		return new ConfigResponse(dbInfo(), current.ollama(),
				// 저장된 키는 화면으로 내보내지 않는다. 있는지만 알려 준다.
				new AiView(current.ai().provider(), current.ai().claudeModel(), "", current.hasClaudeKey()),
				current.stt(), current.recordingsDir(), current.after());
	}

	/** 설정을 저장하고, 바뀐 설정으로 본 시스템 상태를 돌려준다. */
	@PutMapping("/config")
	public SystemStatus setConfig(@Valid @RequestBody ConfigRequest request) {
		if (!PROVIDERS.contains(request.ai().provider())) {
			throw new BadRequestException("사용할 모델을 다시 골라 주세요.");
		}
		if (!LANGUAGES.contains(request.stt().language())) {
			throw new BadRequestException("회의 언어를 다시 골라 주세요.");
		}
		if (!isHttpUrl(request.ollama().url())) {
			throw new BadRequestException("Ollama 주소는 http:// 또는 https://로 시작해야 합니다.");
		}
		if (recording.recordingMeetingId().isPresent()) {
			throw new BadRequestException("녹음 중에는 설정을 바꿀 수 없습니다.");
		}
		String newKey = request.ai().claudeKey() == null ? "" : request.ai().claudeKey().trim();
		String key = newKey.isEmpty() ? store.get().ai().claudeKey() : newKey;
		store.save(new AppSettings(
				new AppSettings.Ollama(request.ollama().url().trim(), request.ollama().model()),
				new AppSettings.Ai(request.ai().provider(), request.ai().claudeModel(), key),
				new AppSettings.Stt(request.stt().language()),
				request.recordingsDir().trim(),
				request.after()));
		// 모델 상태를 보여 주는 화면들이 다시 읽게 한다.
		hub.publish(CHANGED, Map.of());
		return statusService.status();
	}

	private static boolean isHttpUrl(String value) {
		try {
			URI uri = URI.create(value.trim());
			return ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getHost() != null;
		} catch (IllegalArgumentException ex) {
			return false;
		}
	}

	private DbInfo dbInfo() {
		// jdbc:postgresql://host:port/database
		try {
			URI uri = URI.create(datasourceUrl.substring("jdbc:".length()));
			String database = uri.getPath() == null ? "" : uri.getPath().replaceFirst("^/", "");
			return new DbInfo(uri.getHost(), uri.getPort() < 0 ? 5432 : uri.getPort(), datasourceUser, database);
		} catch (RuntimeException ex) {
			return new DbInfo("", 0, datasourceUser, "");
		}
	}
}
