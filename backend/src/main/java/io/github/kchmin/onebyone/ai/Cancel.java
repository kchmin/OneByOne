package io.github.kchmin.onebyone.ai;

/**
 * 글쓰기를 도중에 멈추는 손잡이. 글쓰기를 시작한 쪽이 만들어 넘기고, 멈추고 싶을 때 cancel()을 부른다.
 * (기존 앱의 AbortSignal을 대신한다.)
 */
public final class Cancel {

	private boolean cancelled;
	private Runnable stopper;

	/** 멈춘다. 모델과의 연결을 끊으므로 글쓰기는 AiCancelledException으로 끝난다. 여러 번 불러도 된다. */
	public void cancel() {
		Runnable run;
		synchronized (this) {
			cancelled = true;
			run = stopper;
			stopper = null;
		}
		if (run != null) {
			run.run();
		}
	}

	public synchronized boolean isCancelled() {
		return cancelled;
	}

	/** 멈출 때 할 일(연결 끊기)을 건다. 이미 멈췄으면 바로 한다. */
	void onCancel(Runnable run) {
		synchronized (this) {
			if (!cancelled) {
				stopper = run;
				return;
			}
		}
		run.run();
	}
}
