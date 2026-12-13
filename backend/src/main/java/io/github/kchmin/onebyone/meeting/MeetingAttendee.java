package io.github.kchmin.onebyone.meeting;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** 회의의 참석자 (기존 테이블 `meeting_attendees`) */
@Entity
@Table(name = "meeting_attendees")
public class MeetingAttendee {

	@Embeddable
	public record Key(
			@Column(name = "meeting_id", nullable = false) Integer meetingId,
			@Column(name = "person_id", nullable = false) Integer personId) implements Serializable {
	}

	@EmbeddedId
	private Key key;

	/** 참석자를 적은 순서 */
	@Column(name = "position", nullable = false)
	private Integer position = 0;

	protected MeetingAttendee() {
	}

	public MeetingAttendee(Integer meetingId, Integer personId, Integer position) {
		this.key = new Key(meetingId, personId);
		this.position = position;
	}

	public Integer getMeetingId() {
		return key.meetingId();
	}

	public Integer getPersonId() {
		return key.personId();
	}

	public Integer getPosition() {
		return position;
	}

	public void setPosition(Integer position) {
		this.position = position;
	}
}
