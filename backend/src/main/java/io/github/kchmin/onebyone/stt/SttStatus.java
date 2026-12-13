package io.github.kchmin.onebyone.stt;

/**
 * 음성 인식 엔진의 상태. 기존 앱의 SttState와 같다.
 *
 * @param state stopped, starting, ready, error 중 하나
 * @param error 상태가 error일 때의 이유
 */
public record SttStatus(String state, String error) {

	public static final String STOPPED = "stopped";
	public static final String STARTING = "starting";
	public static final String READY = "ready";
	public static final String ERROR = "error";
}
