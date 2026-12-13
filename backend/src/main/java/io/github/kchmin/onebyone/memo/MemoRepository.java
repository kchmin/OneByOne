package io.github.kchmin.onebyone.memo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MemoRepository extends JpaRepository<Memo, Integer> {

	List<Memo> findByTaskId(Integer taskId);

	/** 할 일마다 연결된 메모지 하나(번호가 가장 작은 것): [할 일 id, 메모 id] */
	@Query("select m.taskId, min(m.id) from Memo m where m.taskId is not null group by m.taskId")
	List<Object[]> findMemoIdsByTask();
}
