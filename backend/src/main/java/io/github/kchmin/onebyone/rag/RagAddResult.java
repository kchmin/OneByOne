package io.github.kchmin.onebyone.rag;

import java.util.List;

/**
 * 파일을 올려 등록한 결과.
 *
 * @param added  등록한 문서
 * @param failed 읽지 못한 파일과 이유
 */
public record RagAddResult(List<RagDocResponse> added, List<Failed> failed) {

	public record Failed(String file, String error) {
	}
}
