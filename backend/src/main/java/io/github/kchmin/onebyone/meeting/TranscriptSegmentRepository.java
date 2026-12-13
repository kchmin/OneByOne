package io.github.kchmin.onebyone.meeting;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TranscriptSegmentRepository extends JpaRepository<TranscriptSegment, Integer> {
}
