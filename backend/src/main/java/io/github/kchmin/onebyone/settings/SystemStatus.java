package io.github.kchmin.onebyone.settings;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 시스템 상태. 기존 앱의 SystemStatus와 같은 모양이다. */
public record SystemStatus(Db db, Stt stt, Llm llm) {

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Db(boolean ok, String error) {
	}

	/** @param state stopped, starting, ready, error */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Stt(String state, String error) {
	}

	/**
	 * @param models   Ollama에 설치된 모델 목록
	 * @param provider 지금 쓰는 쪽 (ollama, claude)
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Llm(boolean ok, List<String> models, String error, String provider) {
	}
}
