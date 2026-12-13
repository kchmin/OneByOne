package io.github.kchmin.onebyone.task;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** 할 일. 할 일 목록, 칸반, 달력이 함께 쓴다. (기존 테이블 `tasks`) */
@Entity
@Table(name = "tasks")
public class Task {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "notes", nullable = false)
	private String notes = "";

	/** todo, doing, done */
	@Column(name = "status", nullable = false)
	private String status = "todo";

	/** 0: 보통, 1: 중요 */
	@Column(name = "priority", nullable = false)
	private Short priority = (short) 0;

	@Column(name = "start_date")
	private LocalDate startDate;

	@Column(name = "due_date")
	private LocalDate dueDate;

	@Column(name = "start_time")
	private LocalTime startTime;

	@Column(name = "end_time")
	private LocalTime endTime;

	@Column(name = "remind_at")
	private Instant remindAt;

	@Column(name = "reminded_at")
	private Instant remindedAt;

	@Column(name = "position", nullable = false)
	private Double position = 0.0;

	@Column(name = "assignee", nullable = false)
	private String assignee = "";

	@Column(name = "meeting_id")
	private Integer meetingId;

	@Column(name = "sprint_id")
	private Integer sprintId;

	@Column(name = "points")
	private Short points;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "tags", nullable = false, columnDefinition = "text[]")
	private String[] tags = new String[0];

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "checklist", nullable = false, columnDefinition = "jsonb")
	private List<ChecklistItem> checklist = new ArrayList<>();

	@Column(name = "completed_at")
	private Instant completedAt;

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

	public String getNotes() {
		return notes;
	}

	public void setNotes(String notes) {
		this.notes = notes;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public Short getPriority() {
		return priority;
	}

	public void setPriority(Short priority) {
		this.priority = priority;
	}

	public LocalDate getStartDate() {
		return startDate;
	}

	public void setStartDate(LocalDate startDate) {
		this.startDate = startDate;
	}

	public LocalDate getDueDate() {
		return dueDate;
	}

	public void setDueDate(LocalDate dueDate) {
		this.dueDate = dueDate;
	}

	public LocalTime getStartTime() {
		return startTime;
	}

	public void setStartTime(LocalTime startTime) {
		this.startTime = startTime;
	}

	public LocalTime getEndTime() {
		return endTime;
	}

	public void setEndTime(LocalTime endTime) {
		this.endTime = endTime;
	}

	public Instant getRemindAt() {
		return remindAt;
	}

	public void setRemindAt(Instant remindAt) {
		this.remindAt = remindAt;
	}

	public Instant getRemindedAt() {
		return remindedAt;
	}

	public void setRemindedAt(Instant remindedAt) {
		this.remindedAt = remindedAt;
	}

	public Double getPosition() {
		return position;
	}

	public void setPosition(Double position) {
		this.position = position;
	}

	public String getAssignee() {
		return assignee;
	}

	public void setAssignee(String assignee) {
		this.assignee = assignee;
	}

	public Integer getMeetingId() {
		return meetingId;
	}

	public void setMeetingId(Integer meetingId) {
		this.meetingId = meetingId;
	}

	public Integer getSprintId() {
		return sprintId;
	}

	public void setSprintId(Integer sprintId) {
		this.sprintId = sprintId;
	}

	public Short getPoints() {
		return points;
	}

	public void setPoints(Short points) {
		this.points = points;
	}

	public String[] getTags() {
		return tags;
	}

	public void setTags(String[] tags) {
		this.tags = tags;
	}

	public List<ChecklistItem> getChecklist() {
		return checklist;
	}

	public void setChecklist(List<ChecklistItem> checklist) {
		this.checklist = checklist;
	}

	public Instant getCompletedAt() {
		return completedAt;
	}

	public void setCompletedAt(Instant completedAt) {
		this.completedAt = completedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
