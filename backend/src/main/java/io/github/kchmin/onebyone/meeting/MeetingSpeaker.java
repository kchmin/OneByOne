package io.github.kchmin.onebyone.meeting;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** 발언자 번호에 붙인 이름 (기존 테이블 `meeting_speakers`) */
@Entity
@Table(name = "meeting_speakers")
public class MeetingSpeaker {

	@Embeddable
	public record Key(
			@Column(name = "meeting_id", nullable = false) Integer meetingId,
			@Column(name = "speaker", nullable = false) Short speaker) implements Serializable {
	}

	@EmbeddedId
	private Key key;

	@Column(name = "name", nullable = false)
	private String name;

	protected MeetingSpeaker() {
	}

	public MeetingSpeaker(Integer meetingId, Short speaker, String name) {
		this.key = new Key(meetingId, speaker);
		this.name = name;
	}

	public Integer getMeetingId() {
		return key.meetingId();
	}

	public Short getSpeaker() {
		return key.speaker();
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}
}
