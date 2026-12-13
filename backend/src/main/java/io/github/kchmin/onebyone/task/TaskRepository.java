package io.github.kchmin.onebyone.task;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TaskRepository extends JpaRepository<Task, Integer> {

	List<Task> findAllByOrderByPositionAscIdAsc();

	/** 맨 뒤 순서. 할 일이 없으면 0 */
	@Query("select coalesce(max(t.position), 0) from Task t")
	double maxPosition();
}
