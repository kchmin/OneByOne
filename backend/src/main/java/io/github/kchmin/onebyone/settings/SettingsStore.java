package io.github.kchmin.onebyone.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 설정을 서버의 파일(데이터 폴더의 config.json)에 저장한다.
 * 파일이 없으면 기존 앱(WorkLog)의 설정에서 해당하는 값을 가져와 시작한다.
 */
@Component
public class SettingsStore {

	private static final Logger log = LoggerFactory.getLogger(SettingsStore.class);

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final Path dataDir;
	private final Path legacyPath;
	private AppSettings cached;

	public SettingsStore(
			@Value("${onebyone.data-dir}") String dataDir,
			@Value("${onebyone.legacy-config:}") String legacyConfig) {
		this.dataDir = Path.of(dataDir);
		this.legacyPath = legacyConfig.isBlank() ? LegacyConfig.defaultPath().orElse(null) : Path.of(legacyConfig);
	}

	public synchronized AppSettings get() {
		if (cached == null) {
			cached = load();
		}
		return cached;
	}

	public synchronized void save(AppSettings settings) {
		try {
			Files.createDirectories(dataDir);
			// 쓰는 도중에 꺼져도 파일이 깨지지 않게, 다른 이름으로 쓴 뒤 바꿔치기한다.
			Path temp = file().resolveSibling("config.json.tmp");
			Files.writeString(temp, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(settings),
					StandardCharsets.UTF_8);
			Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING);
			cached = settings;
		} catch (IOException ex) {
			throw new UncheckedIOException("설정을 저장하지 못했습니다.", ex);
		}
	}

	private Path file() {
		return dataDir.resolve("config.json");
	}

	private AppSettings load() {
		AppSettings base = AppSettings.defaults(dataDir.resolve("recordings").toString());
		if (Files.isRegularFile(file())) {
			try {
				return merge(base, mapper.readTree(Files.readString(file(), StandardCharsets.UTF_8)));
			} catch (Exception ex) {
				log.error("설정 파일을 읽지 못해 기본값을 사용합니다: {}", file(), ex);
				return base;
			}
		}
		Optional<JsonNode> legacy = LegacyConfig.read(legacyPath);
		if (legacy.isEmpty()) {
			return base;
		}
		AppSettings seeded = fromLegacy(base, legacy.get());
		save(seeded);
		log.info("기존 앱(WorkLog)의 설정을 가져왔습니다. Claude API 키는 가져올 수 없어 다시 입력해야 합니다.");
		return seeded;
	}

	/** 저장된 값으로 기본값을 덮는다. 파일에 없는 항목은 기본값으로 남는다. */
	private AppSettings merge(AppSettings base, JsonNode saved) {
		ObjectNode tree = mapper.valueToTree(base);
		deepMerge(tree, saved);
		return mapper.treeToValue(tree, AppSettings.class);
	}

	private static void deepMerge(ObjectNode target, JsonNode source) {
		if (source == null || !source.isObject()) {
			return;
		}
		for (var entry : source.properties()) {
			JsonNode current = target.get(entry.getKey());
			if (current == null) {
				continue; // 모르는 항목은 버린다.
			}
			if (current.isObject()) {
				deepMerge((ObjectNode) current, entry.getValue());
			} else if (!entry.getValue().isNull() && !entry.getValue().isContainer()) {
				target.set(entry.getKey(), entry.getValue());
			}
		}
	}

	/**
	 * 기존 앱의 설정에서 웹에 해당하는 값만 가져온다.
	 * Claude API 키는 Windows 계정에 묶여 암호화돼 있어 가져올 수 없다.
	 */
	private AppSettings fromLegacy(AppSettings base, JsonNode legacy) {
		ObjectNode picked = mapper.createObjectNode();
		for (String field : new String[] { "ollama", "stt", "after", "recordingsDir" }) {
			if (legacy.has(field)) {
				picked.set(field, legacy.get(field));
			}
		}
		if (legacy.path("ai").isObject()) {
			ObjectNode ai = mapper.createObjectNode();
			for (String field : new String[] { "provider", "claudeModel" }) {
				if (legacy.get("ai").has(field)) {
					ai.set(field, legacy.get("ai").get(field));
				}
			}
			picked.set("ai", ai);
		}
		return merge(base, picked);
	}
}
