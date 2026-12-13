package io.github.kchmin.onebyone.meeting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 발언자 구분 엔진의 결과를 발언 기록에 맞추는 계산. 기존 앱의 diarize.ts에서 옮겼다. */
final class Diarization {

	/** 엔진이 한 사람이 말했다고 본 구간 */
	record Turn(double startMs, double endMs, int speaker) {
	}

	private static final Pattern TURN = Pattern
			.compile("^\\s*(\\d+(?:\\.\\d+)?)\\s+--\\s+(\\d+(?:\\.\\d+)?)\\s+speaker_(\\d+).*");

	private Diarization() {
	}

	/** 엔진의 출력("12.345 -- 15.678 speaker_01")을 읽는다. */
	static List<Turn> parseTurns(String output) {
		List<Turn> turns = new ArrayList<>();
		for (String line : output.split("\\R")) {
			Matcher m = TURN.matcher(line);
			if (m.matches()) {
				turns.add(new Turn(Double.parseDouble(m.group(1)) * 1000, Double.parseDouble(m.group(2)) * 1000,
						Integer.parseInt(m.group(3))));
			}
		}
		return turns;
	}

	/**
	 * 발언(받아 적은 구간)마다 가장 오래 겹치는 발언자를 고른다.
	 * 발언자 번호는 처음 말한 순서대로 1부터 다시 매긴다.
	 *
	 * @return 발언 번호 → 발언자 번호 (알 수 없으면 null)
	 */
	static Map<Integer, Integer> assignSpeakers(List<SegmentResponse> segments, List<Turn> turns) {
		Map<Integer, Integer> picked = new LinkedHashMap<>();
		for (SegmentResponse segment : segments) {
			Map<Integer, Double> overlap = new LinkedHashMap<>();
			for (Turn turn : turns) {
				double shared = Math.min(segment.endMs(), turn.endMs()) - Math.max(segment.startMs(), turn.startMs());
				if (shared > 0) {
					overlap.merge(turn.speaker(), shared, Double::sum);
				}
			}
			Integer best = null;
			double most = 0;
			for (Map.Entry<Integer, Double> entry : overlap.entrySet()) {
				if (entry.getValue() > most) {
					best = entry.getKey();
					most = entry.getValue();
				}
			}
			if (best == null) {
				// 겹치는 구간이 없으면 1초 안쪽에서 가장 가까운 발언자를 쓴다.
				double mid = (segment.startMs() + segment.endMs()) / 2.0;
				double nearest = 1000;
				for (Turn turn : turns) {
					double gap = mid < turn.startMs() ? turn.startMs() - mid : mid > turn.endMs() ? mid - turn.endMs() : 0;
					if (gap < nearest) {
						best = turn.speaker();
						nearest = gap;
					}
				}
			}
			picked.put(segment.id(), best);
		}
		Map<Integer, Integer> order = new HashMap<>();
		List<SegmentResponse> ordered = new ArrayList<>(segments);
		ordered.sort(Comparator.comparingInt(SegmentResponse::startMs));
		for (SegmentResponse segment : ordered) {
			Integer speaker = picked.get(segment.id());
			if (speaker != null && !order.containsKey(speaker)) {
				order.put(speaker, order.size() + 1);
			}
		}
		picked.replaceAll((id, speaker) -> speaker == null ? null : order.get(speaker));
		return picked;
	}
}
