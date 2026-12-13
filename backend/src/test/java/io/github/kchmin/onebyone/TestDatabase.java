package io.github.kchmin.onebyone;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;

import org.springframework.test.context.DynamicPropertyRegistry;

import io.github.kchmin.onebyone.settings.LegacyConfig;

/**
 * 추가·수정·삭제를 확인하는 테스트가 쓰는 테스트용 DB(worklog_test).
 * 기존 DB와 같은 서버에 있고 테이블 구조만 같다. `node scripts/make-test-db.mjs`로 만든다.
 * 접속 정보는 기존 앱의 설정에서 읽되, DB 이름은 늘 worklog_test로 바꾼다. 기존 DB를 가리키는 일은 없다.
 */
public final class TestDatabase {

	private static final String NAME = "worklog_test";
	private static Boolean available;

	private TestDatabase() {
	}

	private static Map<String, Object> legacy() {
		return LegacyConfig.datasourceDefaults(LegacyConfig.defaultPath().orElse(null));
	}

	private static String url() {
		String url = String.valueOf(legacy().get("onebyone.legacy.db.url"));
		return url.substring(0, url.lastIndexOf('/') + 1) + NAME;
	}

	/** 테스트용 DB가 있는지. 없으면 테스트를 건너뛴다. (@EnabledIf에서 쓴다) */
	public static synchronized boolean available() {
		if (available == null) {
			Map<String, Object> legacy = legacy();
			if (legacy.isEmpty()) {
				available = false;
			} else {
				try (Connection ignored = DriverManager.getConnection(url(),
						String.valueOf(legacy.get("onebyone.legacy.db.user")),
						String.valueOf(legacy.get("onebyone.legacy.db.password")))) {
					available = true;
				} catch (Exception ex) {
					available = false;
				}
			}
		}
		return available;
	}

	/** @DynamicPropertySource에서 부른다. */
	public static void register(DynamicPropertyRegistry registry) throws Exception {
		Map<String, Object> legacy = legacy();
		Path data = Files.createTempDirectory("onebyone-test");
		registry.add("spring.datasource.url", TestDatabase::url);
		registry.add("spring.datasource.username", () -> legacy.get("onebyone.legacy.db.user"));
		registry.add("spring.datasource.password", () -> legacy.get("onebyone.legacy.db.password"));
		// 실제 설정 파일을 건드리지 않는다.
		registry.add("onebyone.data-dir", data::toString);
		registry.add("onebyone.legacy-config", () -> data.resolve("none.json").toString());
	}
}
