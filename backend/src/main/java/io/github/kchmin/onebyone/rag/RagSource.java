package io.github.kchmin.onebyone.rag;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 답의 근거가 된 대목. 기존 앱의 RagSource 타입과 같은 모양이고, 대화 기록(rag_messages.sources)에 이 모양 그대로 저장한다.
 *
 * @param n     답에서 [1], [2]로 가리키는 번호
 * @param docId 등록한 문서의 ID. 회의록·메모에서 찾은 것이면 0
 * @param kind  어디에서 찾았는지: doc, meeting, memo
 * @param refId 회의록·메모이면 그 회의나 메모의 ID
 * @param label 문서 안의 위치: "3쪽", "시트 매출" 등
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record RagSource(int n, int docId, String kind, Integer refId, String title, String label, String text) {

	RagSource withN(int number) {
		return new RagSource(number, docId, kind, refId, title, label, text);
	}
}
