package io.github.kchmin.onebyone.common;

/** 요청한 대상이 없을 때 던진다. 404로 응답한다. */
public class NotFoundException extends RuntimeException {

	public NotFoundException(String what, Object id) {
		super(what + "을(를) 찾을 수 없습니다: id=" + id);
	}
}
