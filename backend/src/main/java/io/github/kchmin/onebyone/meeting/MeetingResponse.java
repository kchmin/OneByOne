package io.github.kchmin.onebyone.meeting;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 회의 하나. 기존 앱의 Meeting 타입과 같은 모양이다.
 * 다만 녹음 파일의 경로(audioPath)는 서버 안의 경로라서 보내지 않는다. 녹음은 /api/meetings/{id}/audio로 듣는다.
 *
 * @param speakerNames 발언자 번호에 붙인 이름. 이름을 정하지 않은 번호는 들어 있지 않다.
 * @param followupMail 참석자에게 보낼 회의 결과 메일 초안
 */
public record MeetingResponse(Integer id, String title, String place, String location, Instant startedAt,
		Instant endedAt, String status, boolean hasAudio, int attendeeCount, List<String> attendees,
		Integer audioDurationMs, String minutes, List<SegmentResponse> segments, Map<Integer, String> speakerNames,
		String followupMail) {
}
