package io.github.kchmin.onebyone.rag;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 문서를 나눈 검색 단위(대목) (기존 테이블 `rag_chunks`) */
@Entity
@Table(name = "rag_chunks")
public class RagChunk {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "doc_id", nullable = false)
	private Integer docId;

	@Column(name = "seq", nullable = false)
	private Integer seq;

	@Column(name = "label", nullable = false)
	private String label = "";

	@Column(name = "text", nullable = false)
	private String text;

	public Integer getId() {
		return id;
	}

	public Integer getDocId() {
		return docId;
	}

	public void setDocId(Integer docId) {
		this.docId = docId;
	}

	public Integer getSeq() {
		return seq;
	}

	public void setSeq(Integer seq) {
		this.seq = seq;
	}

	public String getLabel() {
		return label;
	}

	public void setLabel(String label) {
		this.label = label;
	}

	public String getText() {
		return text;
	}

	public void setText(String text) {
		this.text = text;
	}
}
