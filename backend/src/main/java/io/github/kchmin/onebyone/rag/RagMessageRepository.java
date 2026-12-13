package io.github.kchmin.onebyone.rag;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RagMessageRepository extends JpaRepository<RagMessage, Integer> {
}
