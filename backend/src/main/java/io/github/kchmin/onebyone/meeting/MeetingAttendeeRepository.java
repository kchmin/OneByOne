package io.github.kchmin.onebyone.meeting;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingAttendeeRepository extends JpaRepository<MeetingAttendee, MeetingAttendee.Key> {
}
