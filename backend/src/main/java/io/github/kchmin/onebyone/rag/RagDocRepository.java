package io.github.kchmin.onebyone.rag;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RagDocRepository extends JpaRepository<RagDoc, Integer> {
}
