package io.github.kchmin.onebyone.meeting;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetingRepository extends JpaRepository<Meeting, Integer> {

	/** 회의 제목만: [회의 id, 제목] */
	@Query("select m.id, m.title from Meeting m where m.id in :ids")
	List<Object[]> findTitles(@Param("ids") Collection<Integer> ids);
}
