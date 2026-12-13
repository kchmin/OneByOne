package io.github.kchmin.onebyone.common;

import java.util.Map;

/**
 * 모든 오류 응답의 형식.
 *
 * @param code    화면이 구분해서 처리할 수 있는 오류 종류 (예: not_found)
 * @param message 사용자에게 보여 줄 수 있는 설명
 * @param fields  입력 오류일 때, 필드 이름과 그 필드의 문제. 그 밖에는 비어 있다.
 */
public record ApiError(String code, String message, Map<String, String> fields) {

	public static ApiError of(String code, String message) {
		return new ApiError(code, message, Map.of());
	}
}
