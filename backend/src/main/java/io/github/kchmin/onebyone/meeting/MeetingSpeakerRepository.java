package io.github.kchmin.onebyone.meeting;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingSpeakerRepository extends JpaRepository<MeetingSpeaker, MeetingSpeaker.Key> {
}
