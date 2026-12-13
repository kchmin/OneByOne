package io.github.kchmin.onebyone.memo;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 메모판에서 메모지를 놓는 자리 계산. 기존 앱의 work.ts에 있던 규칙을 그대로 옮겼다. */
public final class MemoLayout {

	/** 메모지의 기본 크기 */
	public static final int SIZE = 250;
	/** 조절할 수 있는 크기 범위 */
	public static final int MIN = 160;
	public static final int MAX = 900;
	/** 메모지 사이의 간격과 메모판 가장자리의 여백 */
	public static final int GAP = 26;
	public static final int MARGIN = 20;
	/** 이만큼 살짝 걸치는 것은 빈자리로 본다. */
	private static final int SLACK = 40;
	/** 정리할 때 같은 줄로 보는 높이 */
	private static final int ROW_BAND = 140;

	public record Point(int x, int y) {
	}

	public record Rect(Integer x, Integer y, int w, int h) {
	}

	private MemoLayout() {
	}

	static Point slot(int index, int columns) {
		int step = SIZE + GAP;
		return new Point(MARGIN + (index % columns) * step, MARGIN + (index / columns) * step);
	}

	/** 다른 메모지와 겹치지 않는 첫 번째 빈자리를 찾는다. */
	public static Point freeSlot(List<Rect> taken, int columns) {
		int cols = Math.max(1, columns);
		for (int i = 0; i < 500; i++) {
			Point s = slot(i, cols);
			boolean overlaps = taken.stream().anyMatch(m -> {
				int x = m.x() != null ? m.x() : 0;
				int y = m.y() != null ? m.y() : 0;
				return s.x() < x + m.w() - SLACK && x < s.x() + SIZE - SLACK && s.y() < y + m.h() - SLACK
						&& y < s.y() + SIZE - SLACK;
			});
			if (!overlaps) {
				return s;
			}
		}
		return slot(0, cols);
	}

	/**
	 * 흩어진 메모지를 줄 맞춰 다시 놓는다. 고정한 것이 먼저, 그다음 지금 놓인 순서(위에서 아래, 왼쪽에서 오른쪽).
	 * 크기가 서로 달라도 겹치지 않게, 메모판 폭을 넘으면 다음 줄로 넘긴다.
	 *
	 * @return 메모지마다 새 자리. 순서는 놓는 순서(겹치는 순서 z가 된다)
	 */
	public static Map<Memo, Point> tidy(List<Memo> memos, int boardWidth) {
		int limit = Math.max(SIZE + MARGIN * 2, boardWidth > 0 ? boardWidth : 1200);
		// 자리가 없는 메모지(null)는 기존 앱의 SQL 정렬처럼 맨 뒤로 간다.
		List<Memo> ordered = memos.stream()
				.sorted(Comparator.comparing((Memo m) -> !m.getPinned())
						.thenComparing(m -> m.getY() == null ? Integer.MAX_VALUE : m.getY() / ROW_BAND)
						.thenComparing(m -> m.getX() == null ? Integer.MAX_VALUE : m.getX()).thenComparing(Memo::getId))
				.toList();
		Map<Memo, Point> placed = new LinkedHashMap<>();
		int x = MARGIN;
		int y = MARGIN;
		int rowHeight = 0;
		for (Memo memo : ordered) {
			if (x > MARGIN && x + memo.getW() > limit) {
				x = MARGIN;
				y += rowHeight + GAP;
				rowHeight = 0;
			}
			placed.put(memo, new Point(x, y));
			x += memo.getW() + GAP;
			rowHeight = Math.max(rowHeight, memo.getH());
		}
		return placed;
	}

	static int clampSize(double value) {
		return (int) Math.min(MAX, Math.max(MIN, Math.round(value)));
	}

	static int clampPosition(double value) {
		return (int) Math.max(0, Math.round(value));
	}
}
