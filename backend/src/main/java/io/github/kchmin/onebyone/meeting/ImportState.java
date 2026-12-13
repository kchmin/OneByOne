package io.github.kchmin.onebyone.meeting;

/**
 * 가져온 녹음 파일을 처리하는 상태. 기존 앱의 ImportState와 같은 모양이다.
 *
 * @param phase    waiting: 앞선 파일 처리 대기, transcribing: 받아 적는 중, summarizing: 회의록 정리 중, done, error
 * @param progress 받아 적기 진행률 (0~1)
 */
public record ImportState(Integer meetingId, String phase, double progress, String error) {

	public static final String WAITING = "waiting";
	public static final String TRANSCRIBING = "transcribing";
	public static final String SUMMARIZING = "summarizing";
	public static final String DONE = "done";
	public static final String ERROR = "error";

	boolean isBusy() {
		return WAITING.equals(phase) || TRANSCRIBING.equals(phase) || SUMMARIZING.equals(phase);
	}
}
