package io.github.kchmin.onebyone.task;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, Integer> {

	List<Task> findAllByOrderByPositionAscIdAsc();

	/** 맨 뒤 순서. 할 일이 없으면 0 */
	@Query("select coalesce(max(t.position), 0) from Task t")
	double maxPosition();

	/** 스프린트에서 끝내지 못한 할 일을 백로그로 돌려보낸다. @return 돌려보낸 수 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = "update tasks set sprint_id = null, updated_at = now() where sprint_id = :sprintId and status <> 'done'", nativeQuery = true)
	int moveOpenTasksToBacklog(@Param("sprintId") Integer sprintId);

	/** 지우는 스프린트에 들어 있던 할 일을 모두 백로그로 돌려보낸다. (DB의 on delete set null과 같은 결과) */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = "update tasks set sprint_id = null where sprint_id = :sprintId", nativeQuery = true)
	int leaveSprint(@Param("sprintId") Integer sprintId);
}
