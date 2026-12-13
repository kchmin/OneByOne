package io.github.kchmin.onebyone.event;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarEventRepository extends JpaRepository<CalendarEvent, Integer> {

	List<CalendarEvent> findAllByOrderByStartsAtAscIdAsc();
}
