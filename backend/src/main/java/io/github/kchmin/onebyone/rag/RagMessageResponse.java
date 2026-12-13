package io.github.kchmin.onebyone.rag;

import java.time.Instant;
import java.util.List;

/**
 * 문서 Q&A의 대화 한 줄. 기존 앱의 RagMessage 타입과 같은 모양이다.
 *
 * @param category 어느 분류의 대화인지. "*"는 전체
 * @param role     user 또는 assistant
 * @param sources  답의 근거가 된 대목
 */
public record RagMessageResponse(Integer id, String category, String role, String content, List<RagSource> sources,
		Instant createdAt) {
}
