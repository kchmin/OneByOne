package io.github.kchmin.onebyone.common;

/** 요청 내용이 업무 규칙에 맞지 않을 때 던진다. 400으로 응답한다. */
public class BadRequestException extends RuntimeException {

	public BadRequestException(String message) {
		super(message);
	}
}
