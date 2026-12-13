package io.github.kchmin.onebyone.scrum;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.common.Patch;

/** 데일리 스크럼 기록. 규칙은 기존 앱의 scrum.ts와 같다. */
@Service
public class ScrumLogService {

	private final ScrumLogRepository logs;

	public ScrumLogService(ScrumLogRepository logs) {
		this.logs = logs;
	}

	@Transactional(readOnly = true)
	public List<ScrumLogResponse> list() {
		return logs.findTop400ByOrderByLogDateDesc().stream().map(ScrumLogResponse::of).toList();
	}

	/** 날짜별로 한 건만 둔다. 같은 날짜에 다시 저장하면 덮어쓴다 (보내지 않은 칸은 비운다). */
	@Transactional
	public ScrumLogResponse save(Patch patch) {
		LocalDate date = patch.date("date");
		if (date == null) {
			throw Patch.invalid("date");
		}
		ScrumLog log = logs.findByLogDate(date).orElseGet(() -> {
			ScrumLog created = new ScrumLog();
			created.setLogDate(date);
			return created;
		});
		log.setYesterday(Objects.requireNonNullElse(patch.text("yesterday"), ""));
		log.setToday(Objects.requireNonNullElse(patch.text("today"), ""));
		log.setBlockers(Objects.requireNonNullElse(patch.text("blockers"), ""));
		return ScrumLogResponse.of(logs.saveAndFlush(log));
	}

	/** 없는 기록을 지워도 오류가 아니다. */
	@Transactional
	public void delete(Integer id) {
		logs.findById(id).ifPresent(logs::delete);
	}
}
