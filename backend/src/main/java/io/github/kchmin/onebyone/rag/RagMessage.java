package io.github.kchmin.onebyone.rag;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.type.SqlTypes;

/** 문서 Q&A의 질문과 답 (기존 테이블 `rag_messages`) */
@Entity
@Table(name = "rag_messages")
public class RagMessage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "category", nullable = false)
	private String category;

	/** user, assistant */
	@Column(name = "role", nullable = false)
	private String role;

	@Column(name = "content", nullable = false)
	private String content;

	/** 답의 근거가 된 대목들 (JSON 배열) */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "sources", nullable = false, columnDefinition = "jsonb")
	private String sources = "[]";

	@CreationTimestamp(source = SourceType.DB)
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public Integer getId() {
		return id;
	}

	public String getCategory() {
		return category;
	}

	public void setCategory(String category) {
		this.category = category;
	}

	public String getRole() {
		return role;
	}

	public void setRole(String role) {
		this.role = role;
	}

	public String getContent() {
		return content;
	}

	public void setContent(String content) {
		this.content = content;
	}

	public String getSources() {
		return sources;
	}

	public void setSources(String sources) {
		this.sources = sources;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
