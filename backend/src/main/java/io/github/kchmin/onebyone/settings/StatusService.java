package io.github.kchmin.onebyone.settings;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.stt.SttEngine;

/** DB, 음성 인식, 글쓰기 모델의 상태를 모은다. 기존 앱의 systemStatus()와 같은 규칙이다. */
@Service
public class StatusService {

	private static final Logger log = LoggerFactory.getLogger(StatusService.class);

	private final JdbcTemplate jdbc;
	private final SettingsStore settings;
	private final OllamaClient ollama;
	private final SttEngine stt;

	public StatusService(JdbcTemplate jdbc, SettingsStore settings, OllamaClient ollama, SttEngine stt) {
		this.stt = stt;
		this.jdbc = jdbc;
		this.settings = settings;
		this.ollama = ollama;
	}

	public SystemStatus status() {
		// 음성 인식 엔진은 #23에서 붙인다. 그때까지는 "멈춤"이다.
		return new SystemStatus(db(), new SystemStatus.Stt(stt.status().state(), stt.status().error()), llm());
	}

	private SystemStatus.Db db() {
		try {
			jdbc.queryForObject("select 1", Integer.class);
			return new SystemStatus.Db(true, null);
		} catch (Exception ex) {
			log.error("DB 연결 확인 실패", ex);
			return new SystemStatus.Db(false, "데이터베이스에 연결하지 못했습니다.");
		}
	}

	private SystemStatus.Llm llm() {
		AppSettings current = settings.get();
		String provider = current.ai().provider();
		List<String> models = List.of();
		boolean ok = true;
		String error = null;
		try {
			models = ollama.listModels(current.ollama().url());
		} catch (Exception ex) {
			ok = false;
			error = "Ollama에 연결되지 않았습니다.";
			log.warn("Ollama 연결 실패: {}", ex.getMessage());
		}
		// Claude를 쓰도록 설정했으면 Ollama 연결 여부와 상관없이 키가 있는지만 본다.
		if (AppSettings.PROVIDER_CLAUDE.equals(provider)) {
			ok = current.hasClaudeKey();
			error = ok ? null : "Claude API 키가 없습니다.";
		}
		return new SystemStatus.Llm(ok, models, error, provider);
	}
}
