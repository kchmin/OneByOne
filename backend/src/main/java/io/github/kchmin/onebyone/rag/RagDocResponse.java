package io.github.kchmin.onebyone.rag;

import java.time.Instant;

/**
 * 문서 Q&A에 등록한 문서. 기존 앱의 RagDoc 타입과 같은 모양이다.
 * 다만 원본 파일의 경로(sourcePath)는 PC 안의 경로라서 보내지 않고, 파일 이름(sourceName)만 보낸다.
 *
 * @param category   분류. 빈 글자이면 미분류
 * @param sourceName 올린 파일의 이름. 직접 적은 글이면 빈 글자
 * @param chunks     검색 단위(대목) 수
 */
public record RagDocResponse(Integer id, String title, String category, String sourceName, int chars, int chunks,
		Instant createdAt) {
}
