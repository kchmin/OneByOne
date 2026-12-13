package io.github.kchmin.onebyone.memo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.kchmin.onebyone.memo.MemoLayout.Point;
import io.github.kchmin.onebyone.memo.MemoLayout.Rect;

class MemoLayoutTest {

	private static Memo memo(int id, Integer x, Integer y, int w, int h, boolean pinned) {
		Memo memo = new Memo();
		ReflectionTestUtils.setField(memo, "id", id);
		memo.setX(x);
		memo.setY(y);
		memo.setW(w);
		memo.setH(h);
		memo.setPinned(pinned);
		return memo;
	}

	@Test
	@DisplayName("빈 메모판에서는 왼쪽 위부터, 줄이 차면 다음 줄로 간다")
	void freeSlot_차례로_채운다() {
		List<Rect> taken = new ArrayList<>();
		List<Point> points = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Point at = MemoLayout.freeSlot(taken, 3);
			points.add(at);
			taken.add(new Rect(at.x(), at.y(), 250, 250));
		}
		assertThat(points).containsExactly(new Point(20, 20), new Point(296, 20), new Point(572, 20), new Point(20, 296));
	}

	@Test
	@DisplayName("살짝 걸치는 자리는 빈자리로 보고, 많이 겹치면 건너뛴다")
	void freeSlot_걸침과_겹침() {
		assertThat(MemoLayout.freeSlot(List.of(new Rect(240, 20, 250, 250)), 3)).isEqualTo(new Point(20, 20));
		assertThat(MemoLayout.freeSlot(List.of(new Rect(100, 20, 250, 250)), 3)).isEqualTo(new Point(572, 20));
		// 자리가 없는 메모지(null)는 왼쪽 위에 있는 것으로 본다.
		assertThat(MemoLayout.freeSlot(List.of(new Rect(null, null, 250, 250)), 3)).isEqualTo(new Point(296, 20));
	}

	@Test
	@DisplayName("정리하면 고정한 것부터, 위에서 아래 왼쪽에서 오른쪽 순서로 겹치지 않게 놓는다")
	void tidy_순서와_줄바꿈() {
		Memo pinned = memo(1, 700, 700, 250, 250, true);
		Memo topRight = memo(2, 500, 30, 300, 400, false);
		Memo topLeft = memo(3, 40, 100, 250, 250, false);
		Memo below = memo(4, 10, 300, 250, 250, false);

		Map<Memo, Point> placed = MemoLayout.tidy(List.of(below, topRight, topLeft, pinned), 900);

		assertThat(placed.keySet()).containsExactly(pinned, topLeft, topRight, below);
		assertThat(placed.values()).containsExactly(new Point(20, 20), new Point(296, 20), new Point(572, 20),
				new Point(20, 446));
	}

	@Test
	@DisplayName("메모판이 좁아도 한 줄에 하나는 놓는다")
	void tidy_좁은_메모판() {
		Map<Memo, Point> placed = MemoLayout.tidy(List.of(memo(1, 0, 0, 250, 200, false), memo(2, 300, 0, 250, 250, false)),
				100);
		assertThat(placed.values()).containsExactly(new Point(20, 20), new Point(20, 246));
	}

	@Test
	@DisplayName("크기와 위치는 정해진 범위 안으로 맞춘다")
	void clamp() {
		assertThat(MemoLayout.clampSize(10)).isEqualTo(160);
		assertThat(MemoLayout.clampSize(5000)).isEqualTo(900);
		assertThat(MemoLayout.clampSize(300.6)).isEqualTo(301);
		assertThat(MemoLayout.clampPosition(-30)).isZero();
		assertThat(MemoLayout.clampPosition(12.4)).isEqualTo(12);
	}
}
