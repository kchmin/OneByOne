package io.github.kchmin.onebyone.rag;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RagChunkRepository extends JpaRepository<RagChunk, Integer> {
}
