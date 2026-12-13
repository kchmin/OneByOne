package io.github.kchmin.onebyone.ai;

/** 글을 쓰는 도중에 멈췄을 때 던진다. 오류로 알리지 않는다. */
public class AiCancelledException extends RuntimeException {

	public AiCancelledException() {
		super("글쓰기를 멈췄습니다.");
	}
}
