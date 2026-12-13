package io.github.kchmin.onebyone.scrum;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ScrumLogRepository extends JpaRepository<ScrumLog, Integer> {

	/** 최근 날짜부터 400건 (기존 앱과 같은 개수) */
	List<ScrumLog> findTop400ByOrderByLogDateDesc();

	Optional<ScrumLog> findByLogDate(LocalDate logDate);
}
