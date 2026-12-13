package io.github.kchmin.onebyone.scrum;

import java.time.LocalDate;

/** 화면에 보내는 데일리 스크럼 기록. 기존 앱의 ScrumLog 타입과 같은 모양이다. */
public record ScrumLogResponse(Integer id, LocalDate date, String yesterday, String today, String blockers) {

	static ScrumLogResponse of(ScrumLog log) {
		return new ScrumLogResponse(log.getId(), log.getLogDate(), log.getYesterday(), log.getToday(), log.getBlockers());
	}
}
