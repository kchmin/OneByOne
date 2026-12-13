package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.meeting.Diarization.Turn;

class DiarizationTest {

	private static SegmentResponse segment(int id, int startMs, int endMs) {
		return new SegmentResponse(id, 1, startMs, endMs, "발언", null);
	}

	@Test
	@DisplayName("엔진의 출력에서 발언자 구간을 읽는다")
	void parseTurns() {
		String output = """
				Started
				0.318 -- 6.865 speaker_00
				7.017 -- 10.747 speaker_01
				  12.5 -- 15 speaker_10 extra
				Duration : 16.000 s
				Elapsed seconds: 1.234 s
				speaker_02 without time
				""";

		assertThat(Diarization.parseTurns(output)).containsExactly(new Turn(318, 6865, 0), new Turn(7017, 10747, 1),
				new Turn(12500, 15000, 10));
		assertThat(Diarization.parseTurns("")).isEmpty();
		assertThat(Diarization.parseTurns("a\r\n1.0 -- 2.0 speaker_03\r\n")).containsExactly(new Turn(1000, 2000, 3));
	}

	@Test
	@DisplayName("발언마다 가장 오래 겹치는 발언자를 고르고, 처음 말한 순서대로 1부터 번호를 매긴다")
	void assignSpeakers() {
		List<Turn> turns = List.of(new Turn(0, 5000, 7), new Turn(5000, 9000, 2), new Turn(9000, 12000, 7));
		// 일부러 시간 순서와 다르게 넣는다.
		List<SegmentResponse> segments = List.of(segment(30, 9500, 11000), segment(10, 500, 4000),
				segment(20, 4000, 8000));

		Map<Integer, Integer> assigned = Diarization.assignSpeakers(segments, turns);

		// 가장 먼저 말한 7번이 1, 그다음 2번이 2
		assertThat(assigned).containsEntry(10, 1).containsEntry(20, 2).containsEntry(30, 1).hasSize(3);
	}

	@Test
	@DisplayName("겹치는 구간이 없으면 1초 안쪽에서 가장 가까운 발언자를 쓰고, 그것도 없으면 비워 둔다")
	void assignSpeakers_가까운_발언자() {
		List<Turn> turns = List.of(new Turn(0, 2000, 0), new Turn(10_000, 12_000, 1));
		List<SegmentResponse> segments = List.of(segment(1, 2200, 2800), segment(2, 5000, 6000),
				segment(3, 9300, 9900));

		Map<Integer, Integer> assigned = Diarization.assignSpeakers(segments, turns);

		Map<Integer, Integer> expected = new HashMap<>();
		expected.put(1, 1);
		expected.put(2, null);
		expected.put(3, 2);
		assertThat(assigned).isEqualTo(expected);
	}

	@Test
	@DisplayName("구간이 하나도 없으면 모두 비워 둔다")
	void assignSpeakers_구간_없음() {
		Map<Integer, Integer> assigned = Diarization.assignSpeakers(List.of(segment(1, 0, 1000)), List.of());

		assertThat(assigned).containsOnlyKeys(1);
		assertThat(assigned.get(1)).isNull();
	}
}
