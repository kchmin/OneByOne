package io.github.kchmin.onebyone.meeting;

import java.time.Instant;

/** 목록에 보이는 회의. 기존 앱의 MeetingSummary 타입과 같은 모양이다. */
public record MeetingSummaryResponse(Integer id, String title, String place, String location, Instant startedAt,
		Instant endedAt, String status, boolean hasAudio, int attendeeCount) {
}
