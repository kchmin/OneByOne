package io.github.kchmin.onebyone.settings;

/**
 * 서버에 저장하는 설정. 기존 앱의 AppConfig에서 웹에 해당하는 항목만 옮긴 것이다.
 * DB 접속 정보는 서버를 시작할 때 정해지므로 여기에 없다.
 * 마이크와 녹음할 소리는 브라우저마다 다르므로 브라우저에 저장한다(#24).
 */
public record AppSettings(Ollama ollama, Ai ai, Stt stt, String recordingsDir, After after) {

	public static final String PROVIDER_OLLAMA = "ollama";
	public static final String PROVIDER_CLAUDE = "claude";

	/** 이 PC의 로컬 모델 */
	public record Ollama(String url, String model) {
	}

	/**
	 * 회의록·보고서·메일을 쓰는 모델.
	 *
	 * @param provider    ollama 또는 claude
	 * @param claudeKey   저장된 API 키. 화면으로는 내보내지 않는다.
	 */
	public record Ai(String provider, String claudeModel, String claudeKey) {
	}

	public record Stt(String language) {
	}

	/** 회의(녹음, 가져오기)가 끝난 뒤 자동으로 할 일 */
	public record After(boolean tasks, boolean mail, boolean speakers) {
	}

	/** 기존 앱의 기본값과 같다. */
	public static AppSettings defaults(String recordingsDir) {
		return new AppSettings(
				new Ollama("http://127.0.0.1:11434", ""),
				new Ai(PROVIDER_OLLAMA, "claude-opus-5-5", ""),
				new Stt("ko"),
				recordingsDir,
				new After(true, true, true));
	}

	public boolean hasClaudeKey() {
		return ai.claudeKey() != null && !ai.claudeKey().isEmpty();
	}
}
