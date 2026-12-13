package io.github.kchmin.onebyone.rag;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;

/** 문서 Q&A에 등록한 문서 (기존 테이블 `rag_docs`) */
@Entity
@Table(name = "rag_docs")
public class RagDoc {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "category", nullable = false)
	private String category = "";

	@Column(name = "source_path", nullable = false)
	private String sourcePath = "";

	@Column(name = "chars", nullable = false)
	private Integer chars = 0;

	@CreationTimestamp(source = SourceType.DB)
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public Integer getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getCategory() {
		return category;
	}

	public void setCategory(String category) {
		this.category = category;
	}

	public String getSourcePath() {
		return sourcePath;
	}

	public void setSourcePath(String sourcePath) {
		this.sourcePath = sourcePath;
	}

	public Integer getChars() {
		return chars;
	}

	public void setChars(Integer chars) {
		this.chars = chars;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
