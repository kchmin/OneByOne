package io.github.kchmin.onebyone.search;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 전체 검색 결과 한 건. 기존 앱의 SearchResult 타입과 같은 모양이다.
 *
 * @param kind meeting, task, event, memo, scrum
 * @param snippet 찾은 말 주변의 글
 * @param date 회의·일정·메모는 일시, 할 일은 기한(YYYY-MM-DD), 데일리 스크럼은 날짜
 * @param done 할 일만: 끝낸 일인지
 */
public record SearchResult(String kind, Integer id, String title, String snippet, String date,
		@JsonInclude(JsonInclude.Include.NON_NULL) Boolean done) {
}
