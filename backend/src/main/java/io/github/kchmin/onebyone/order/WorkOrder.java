package io.github.kchmin.onebyone.order;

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

/** 작업 지시 (기존 테이블 `work_orders`) */
@Entity
@Table(name = "work_orders")
public class WorkOrder {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "title", nullable = false)
	private String title = "";

	@Column(name = "instruction", nullable = false)
	private String instruction = "";

	@Column(name = "folder", nullable = false)
	private String folder = "";

	@Column(name = "allow_edits", nullable = false)
	private Boolean allowEdits = false;

	@Column(name = "allow_commands", nullable = false)
	private Boolean allowCommands = false;

	/** idle, running, done, error, stopped */
	@Column(name = "status", nullable = false)
	private String status = "idle";

	@Column(name = "result", nullable = false)
	private String result = "";

	@Column(name = "log", nullable = false)
	private String log = "";

	@Column(name = "error", nullable = false)
	private String error = "";

	@Column(name = "session_id", nullable = false)
	private String sessionId = "";

	@Column(name = "task_id")
	private Integer taskId;

	@Column(name = "started_at")
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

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

	public String getInstruction() {
		return instruction;
	}

	public void setInstruction(String instruction) {
		this.instruction = instruction;
	}

	public String getFolder() {
		return folder;
	}

	public void setFolder(String folder) {
		this.folder = folder;
	}

	public Boolean getAllowEdits() {
		return allowEdits;
	}

	public void setAllowEdits(Boolean allowEdits) {
		this.allowEdits = allowEdits;
	}

	public Boolean getAllowCommands() {
		return allowCommands;
	}

	public void setAllowCommands(Boolean allowCommands) {
		this.allowCommands = allowCommands;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getResult() {
		return result;
	}

	public void setResult(String result) {
		this.result = result;
	}

	public String getLog() {
		return log;
	}

	public void setLog(String log) {
		this.log = log;
	}

	public String getError() {
		return error;
	}

	public void setError(String error) {
		this.error = error;
	}

	public String getSessionId() {
		return sessionId;
	}

	public void setSessionId(String sessionId) {
		this.sessionId = sessionId;
	}

	public Integer getTaskId() {
		return taskId;
	}

	public void setTaskId(Integer taskId) {
		this.taskId = taskId;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public void setStartedAt(Instant startedAt) {
		this.startedAt = startedAt;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}

	public void setFinishedAt(Instant finishedAt) {
		this.finishedAt = finishedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
