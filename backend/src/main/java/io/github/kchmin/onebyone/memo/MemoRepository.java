package io.github.kchmin.onebyone.memo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MemoRepository extends JpaRepository<Memo, Integer> {

	List<Memo> findByTaskId(Integer taskId);

	/** 겹치는 순서대로 (아래에 깔린 것부터) */
	List<Memo> findAllByOrderByZAscIdAsc();

	Optional<Memo> findFirstByTaskIdOrderByIdAsc(Integer taskId);

	/** 맨 위에 있는 메모지의 순서. 메모지가 없으면 0 */
	@Query("select coalesce(max(m.z), 0) from Memo m")
	int maxZ();

	/** 할 일마다 연결된 메모지 하나(번호가 가장 작은 것): [할 일 id, 메모 id] */
	@Query("select m.taskId, min(m.id) from Memo m where m.taskId is not null group by m.taskId")
	List<Object[]> findMemoIdsByTask();
}
