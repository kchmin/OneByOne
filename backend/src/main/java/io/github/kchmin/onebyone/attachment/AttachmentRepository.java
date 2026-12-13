package io.github.kchmin.onebyone.attachment;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AttachmentRepository extends JpaRepository<Attachment, Integer> {

	List<Attachment> findByOwnerKindAndOwnerIdOrderByIdAsc(String ownerKind, Integer ownerId);
}
