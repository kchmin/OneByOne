package io.github.kchmin.onebyone.attachment;

import java.time.Instant;

/**
 * 화면에 보내는 첨부 파일. 기존 앱의 Attachment 타입에서 path를 뺀 것이다.
 * 서버의 파일 경로는 화면에 필요하지 않아 보내지 않는다.
 */
public record AttachmentResponse(Integer id, String ownerKind, Integer ownerId, String name, long size,
		Instant createdAt) {

	static AttachmentResponse of(Attachment file) {
		return new AttachmentResponse(file.getId(), file.getOwnerKind(), file.getOwnerId(), file.getName(),
				file.getSize(), file.getCreatedAt());
	}
}
