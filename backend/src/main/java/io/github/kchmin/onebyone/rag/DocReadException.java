package io.github.kchmin.onebyone.rag;

/** 문서를 읽지 못했다. 메시지를 사용자에게 그대로 보여 준다. */
public class DocReadException extends RuntimeException {

	public DocReadException(String message) {
		super(message);
	}
}
