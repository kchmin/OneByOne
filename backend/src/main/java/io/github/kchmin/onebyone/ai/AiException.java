package io.github.kchmin.onebyone.ai;

/** 글쓰기 모델을 부르지 못했을 때 던진다. 메시지는 사용자에게 그대로 보여 준다. */
public class AiException extends RuntimeException {

	public AiException(String message) {
		super(message);
	}

	public AiException(String message, Throwable cause) {
		super(message, cause);
	}
}
