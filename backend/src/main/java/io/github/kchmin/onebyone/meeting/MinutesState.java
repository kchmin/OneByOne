package io.github.kchmin.onebyone.meeting;

/**
 * 회의록을 쓰는 상태. 기존 앱의 MinutesState와 같은 모양이다.
 *
 * @param running 지금 쓰고 있는지
 * @param text    쓰는 중인 글 (지금까지 쓴 전체)
 * @param error   쓰지 못한 이유
 */
public record MinutesState(Integer meetingId, boolean running, String text, String error) {
}
