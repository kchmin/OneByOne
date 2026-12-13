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
import org.hibernate.annotations.UpdateTimestamp;

/** 회의 (기존 테이블 `meetings`) */
@Entity
@Table(name = "meetings")
public class Meeting {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "place", nullable = false)
	private String place = "";

	@Column(name = "location", nullable = false)
	private String location = "";

	@Column(name = "started_at", nullable = false)
	private Instant startedAt = Instant.now();

	@Column(name = "ended_at")
	private Instant endedAt;

	/** draft, recording, done */
	@Column(name = "status", nullable = false)
	private String status = "draft";

	@Column(name = "audio_path")
	private String audioPath;

	@Column(name = "audio_duration_ms")
	private Integer audioDurationMs;

	@Column(name = "minutes", nullable = false)
	private String minutes = "";

	/** 회의록에 반영한 마지막 문장의 ID */
	@Column(name = "minutes_segment_id", nullable = false)
	private Integer minutesSegmentId = 0;

	@Column(name = "followup_mail", nullable = false)
	private String followupMail = "";

	@CreationTimestamp(source = SourceType.DB)
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp(source = SourceType.DB)
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public Integer getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getPlace() {
		return place;
	}

	public void setPlace(String place) {
		this.place = place;
	}

	public String getLocation() {
		return location;
	}

	public void setLocation(String location) {
		this.location = location;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public void setStartedAt(Instant startedAt) {
		this.startedAt = startedAt;
	}

	public Instant getEndedAt() {
		return endedAt;
	}

	public void setEndedAt(Instant endedAt) {
		this.endedAt = endedAt;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getAudioPath() {
		return audioPath;
	}

	public void setAudioPath(String audioPath) {
		this.audioPath = audioPath;
	}

	public Integer getAudioDurationMs() {
		return audioDurationMs;
	}

	public void setAudioDurationMs(Integer audioDurationMs) {
		this.audioDurationMs = audioDurationMs;
	}

	public String getMinutes() {
		return minutes;
	}

	public void setMinutes(String minutes) {
		this.minutes = minutes;
	}

	public Integer getMinutesSegmentId() {
		return minutesSegmentId;
	}

	public void setMinutesSegmentId(Integer minutesSegmentId) {
		this.minutesSegmentId = minutesSegmentId;
	}

	public String getFollowupMail() {
		return followupMail;
	}

	public void setFollowupMail(String followupMail) {
		this.followupMail = followupMail;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
