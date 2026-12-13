package io.github.kchmin.onebyone.meeting;

/** 받아 적은 문장. 기존 앱의 Segment 타입과 같은 모양이다. speaker는 발언자 번호(1부터), 구분하지 않았으면 null */
public record SegmentResponse(Integer id, Integer meetingId, int startMs, int endMs, String text, Integer speaker) {
}
