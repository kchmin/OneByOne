package io.github.kchmin.onebyone.scrum;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SprintRepository extends JpaRepository<Sprint, Integer> {

	/** 최근에 시작하는 것부터 */
	List<Sprint> findAllByOrderByStartDateDescIdDesc();

	/** 이 스프린트 말고 해당 상태인 다른 스프린트 */
	Optional<Sprint> findFirstByStatusAndIdNot(String status, Integer id);
}
