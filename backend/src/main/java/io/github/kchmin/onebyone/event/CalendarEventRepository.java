package io.github.kchmin.onebyone.event;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarEventRepository extends JpaRepository<CalendarEvent, Integer> {
}
