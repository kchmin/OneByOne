package io.github.kchmin.onebyone.memo;

import java.time.Instant;

/** 화면에 보내는 메모지. 기존 앱의 Memo 타입과 같은 모양이다. */
public record MemoResponse(Integer id, String content, String color, boolean pinned, int x, int y, int w, int h, int z,
		Integer taskId, String taskStatus, Instant updatedAt) {

	static MemoResponse of(Memo memo, String taskStatus) {
		return new MemoResponse(memo.getId(), memo.getContent(), memo.getColor(), memo.getPinned(),
				memo.getX() != null ? memo.getX() : MemoLayout.MARGIN, memo.getY() != null ? memo.getY() : MemoLayout.MARGIN,
				memo.getW(), memo.getH(), memo.getZ(), memo.getTaskId(), taskStatus, memo.getUpdatedAt());
	}
}
