package io.github.kchmin.onebyone.settings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 기존 앱(WorkLog)이 이 PC에 저장해 둔 설정 파일(config.json)을 읽는다.
 * 읽기만 하고 고치지 않는다.
 */
public final class LegacyConfig {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private LegacyConfig() {
	}

	/** 기존 앱의 설정 파일 위치. 찾을 수 없으면 비어 있다. */
	public static Optional<Path> defaultPath() {
		String appData = System.getenv("APPDATA");
		if (appData == null || appData.isBlank()) {
			return Optional.empty();
		}
		return Optional.of(Path.of(appData, "WorkLog", "config.json"));
	}

	public static Optional<JsonNode> read(Path path) {
		try {
			if (path == null || !Files.isRegularFile(path)) {
				return Optional.empty();
			}
			return Optional.of(MAPPER.readTree(Files.readString(path)));
		} catch (Exception ex) {
			// 파일이 깨져 있으면 없는 것으로 본다.
			return Optional.empty();
		}
	}

	/**
	 * 기존 앱이 쓰던 DB 접속 정보를 Spring 설정 값으로 바꾼다.
	 * 환경 변수(ONEBYONE_DB_*)를 주지 않았을 때의 기본값으로 쓴다.
	 */
	public static Map<String, Object> datasourceDefaults(Path path) {
		Map<String, Object> values = new HashMap<>();
		read(path).map(root -> root.get("db")).filter(JsonNode::isObject).ifPresent(db -> {
			String host = text(db, "host", "localhost");
			int port = db.path("port").asInt(5432);
			String database = text(db, "database", "worklog");
			values.put("onebyone.legacy.db.url", "jdbc:postgresql://" + host + ":" + port + "/" + database);
			values.put("onebyone.legacy.db.user", text(db, "user", "postgres"));
			values.put("onebyone.legacy.db.password", text(db, "password", ""));
		});
		return values;
	}

	static String text(JsonNode node, String field, String fallback) {
		JsonNode value = node.get(field);
		return value != null && value.isString() && !value.asString().isBlank() ? value.asString() : fallback;
	}
}
