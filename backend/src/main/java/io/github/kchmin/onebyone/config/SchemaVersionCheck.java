package io.github.kchmin.onebyone.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 기존 앱(WorkLog)이 관리하는 스키마 버전이 이 서버가 아는 버전인지 확인한다.
 * 이 서버는 스키마를 만들거나 바꾸지 않는다. 버전이 낮으면 필요한 열이 없으므로 시작하지 않는다.
 */
@Component
public class SchemaVersionCheck implements ApplicationRunner {

	/** 이 서버의 엔티티가 기준으로 삼은 버전 (기존 앱 db.ts의 MIGRATIONS 개수) */
	public static final int EXPECTED = 13;

	private static final Logger log = LoggerFactory.getLogger(SchemaVersionCheck.class);

	private final JdbcTemplate jdbc;

	public SchemaVersionCheck(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public void run(ApplicationArguments args) {
		int version = currentVersion();
		if (version < EXPECTED) {
			throw new IllegalStateException("DB의 스키마 버전(" + version + ")이 필요한 버전(" + EXPECTED
					+ ")보다 낮습니다. 기존 앱(WorkLog)을 최신으로 한 번 실행해 스키마를 올려 주세요.");
		}
		if (version > EXPECTED) {
			log.warn("DB의 스키마 버전({})이 이 서버가 아는 버전({})보다 높습니다. 기존 앱에서 추가된 변경을 확인하세요.",
					version, EXPECTED);
		}
	}

	public int currentVersion() {
		Integer version = jdbc.queryForObject("select coalesce(max(version), 0) from schema_version", Integer.class);
		return version == null ? 0 : version;
	}
}
