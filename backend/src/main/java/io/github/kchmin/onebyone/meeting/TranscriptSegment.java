package io.github.kchmin.onebyone.meeting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;

/** 받아 적은 문장 (기존 테이블 `transcript_segments`) */
@Entity
@Table(name = "transcript_segments")
public class TranscriptSegment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "meeting_id", nullable = false)
	private Integer meetingId;

	@Column(name = "start_ms", nullable = false)
	private Integer startMs;

	@Column(name = "end_ms", nullable = false)
	private Integer endMs;

	@Column(name = "text", nullable = false)
	private String text;

	/** 발언자 번호 (1부터). 구분하지 않았으면 null */
	@Column(name = "speaker")
	private Short speaker;

	@CreationTimestamp(source = SourceType.DB)
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public Integer getId() {
		return id;
	}

	public Integer getMeetingId() {
		return meetingId;
	}

	public void setMeetingId(Integer meetingId) {
		this.meetingId = meetingId;
	}

	public Integer getStartMs() {
		return startMs;
	}

	public void setStartMs(Integer startMs) {
		this.startMs = startMs;
	}

	public Integer getEndMs() {
		return endMs;
	}

	public void setEndMs(Integer endMs) {
		this.endMs = endMs;
	}

	public String getText() {
		return text;
	}

	public void setText(String text) {
		this.text = text;
	}

	public Short getSpeaker() {
		return speaker;
	}

	public void setSpeaker(Short speaker) {
		this.speaker = speaker;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
