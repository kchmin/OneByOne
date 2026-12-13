package io.github.kchmin.onebyone.stt;

/** 음성 인식을 하지 못했을 때 던진다. 메시지는 사용자에게 그대로 보여 준다. */
public class SttException extends RuntimeException {

	public SttException(String message) {
		super(message);
	}

	public SttException(String message, Throwable cause) {
		super(message, cause);
	}
}
