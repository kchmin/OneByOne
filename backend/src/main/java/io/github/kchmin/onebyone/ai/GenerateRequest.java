package io.github.kchmin.onebyone.ai;

import java.util.function.Consumer;

/**
 * 글쓰기 요청.
 *
 * @param system 모델에게 주는 지시
 * @param user   쓸 거리
 * @param onText 글이 늘어날 때마다 지금까지 쓴 글 전체를 받는다. 필요 없으면 null
 * @param cancel 도중에 멈출 때 쓴다. 필요 없으면 null
 */
public record GenerateRequest(String system, String user, Consumer<String> onText, Cancel cancel) {

	public GenerateRequest(String system, String user) {
		this(system, user, null, null);
	}

	void emit(String full) {
		if (onText != null) {
			onText.accept(full);
		}
	}

	boolean isCancelled() {
		return cancel != null && cancel.isCancelled();
	}

	void onCancel(Runnable run) {
		if (cancel != null) {
			cancel.onCancel(run);
		}
	}
}
