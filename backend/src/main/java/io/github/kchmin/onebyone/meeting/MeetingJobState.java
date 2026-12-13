package io.github.kchmin.onebyone.meeting;

/**
 * 회의에 딸린 오래 걸리는 작업의 상태. 기존 앱의 MeetingJobState와 같은 모양이다.
 *
 * @param job  diarize: 발언자 구분, mail: 회의 결과 메일 초안
 * @param text 메일 초안처럼 쓰는 중인 글
 */
public record MeetingJobState(Integer meetingId, String job, boolean running, String text, String error) {

	/** 상태가 바뀌면 알린다. (기존 앱의 onMeetingJob) */
	public static final String EVENT = "meetingJob";
	public static final String DIARIZE = "diarize";
	public static final String MAIL = "mail";
}
