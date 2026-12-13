package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MinutesTextTest {

	@Test
	@DisplayName("녹음 안의 위치는 mm:ss, 한 시간이 넘으면 h:mm:ss")
	void formatClock() {
		assertThat(MinutesText.formatClock(0)).isEqualTo("00:00");
		assertThat(MinutesText.formatClock(65_999)).isEqualTo("01:05");
		assertThat(MinutesText.formatClock(3_725_000)).isEqualTo("1:02:05");
		assertThat(MinutesText.formatClock(-5)).isEqualTo("00:00");
	}

	@Test
	@DisplayName("할 일의 담당자가 발언이나 참석자에 없는 이름이면 이름을 지운다")
	void removeInventedAssignees_이름() {
		String minutes = """
				## 주요 논의
				- 홍길동: 논의 항목의 이름은 건드리지 않는다

				## 할 일
				- 김민수: 견적서 보내기 (기한: 다음 주 화요일)
				- 박지어낸: 회의실 예약
				- **이영희 과장**: 자료 정리
				- 담당자: 일정 확인
				- 담당자 미정: 장소 섭외
				- 이름 없는 할 일
				* 최없는: 별표 글머리""";

		String cleaned = MinutesText.removeInventedAssignees(minutes, "김민수\n이영희\n견적서는 제가 보내겠습니다");

		assertThat(cleaned).isEqualTo("""
				## 주요 논의
				- 홍길동: 논의 항목의 이름은 건드리지 않는다

				## 할 일
				- 김민수: 견적서 보내기 (기한: 다음 주 화요일)
				- 회의실 예약
				- **이영희 과장**: 자료 정리
				- 일정 확인
				- 장소 섭외
				- 이름 없는 할 일
				* 별표 글머리""");
	}

	@Test
	@DisplayName("내용 없는 기한 표기는 지우고, 할 일 밖의 것은 그대로 둔다")
	void removeInventedAssignees_기한() {
		String minutes = """
				## 결정 사항
				- 출시일 확정 (기한: 없음)

				### 할 일 목록
				- 김민수: 견적서 보내기 (기한: 없음)
				- 자료 정리 (기한 : 미정)
				- 장소 섭외 (기한: 언급 없음)
				- 일정 확인 (기한: 금요일)

				## 기타
				- 박지어낸: 여기는 할 일이 아니다 (기한: 없음)""";

		assertThat(MinutesText.removeInventedAssignees(minutes, "김민수")).isEqualTo("""
				## 결정 사항
				- 출시일 확정 (기한: 없음)

				### 할 일 목록
				- 김민수: 견적서 보내기
				- 자료 정리
				- 장소 섭외
				- 일정 확인 (기한: 금요일)

				## 기타
				- 박지어낸: 여기는 할 일이 아니다 (기한: 없음)""");
	}

	@Test
	@DisplayName("모델이 글을 코드 블록으로 감쌌으면 벗긴다")
	void stripFences() {
		assertThat(MinutesText.stripFences("```markdown\n## 요약\n내용\n```\n")).isEqualTo("## 요약\n내용");
		assertThat(MinutesText.stripFences("```\n## 요약\n```")).isEqualTo("## 요약");
		assertThat(MinutesText.stripFences("  ## 요약\n글 안의 ``` 는 둔다\n끝  ")).isEqualTo("## 요약\n글 안의 ``` 는 둔다\n끝");
	}

	@Test
	@DisplayName("발언 한 줄: 발언자를 구분했으면 이름(없으면 화자 번호)을 붙인다")
	void line() {
		MeetingResponse meeting = new MeetingResponse(1, "회의", "", "", Instant.now(), null, "done", false, 0, List.of(),
				null, "", List.of(), Map.of(1, "김민수"), "");

		assertThat(MinutesService.line(meeting, new SegmentResponse(1, 1, 65_000, 70_000, "안녕하세요", null)))
				.isEqualTo("[01:05] 안녕하세요");
		assertThat(MinutesService.line(meeting, new SegmentResponse(2, 1, 0, 1000, "네", 1))).isEqualTo("[00:00] 김민수: 네");
		assertThat(MinutesService.line(meeting, new SegmentResponse(3, 1, 0, 1000, "네", 2))).isEqualTo("[00:00] 화자 2: 네");
	}

	@Test
	@DisplayName("일시는 기존 앱과 같은 모양으로 적는다")
	void localDateTime() {
		Instant afternoon = java.time.LocalDateTime.of(2026, 12, 3, 16, 4, 5).atZone(ZoneId.systemDefault()).toInstant();
		Instant morning = java.time.LocalDateTime.of(2026, 1, 13, 9, 30, 0).atZone(ZoneId.systemDefault()).toInstant();

		assertThat(MinutesService.localDateTime(afternoon)).isEqualTo("2026. 12. 3. 오후 4:04:05");
		assertThat(MinutesService.localDateTime(morning)).isEqualTo("2026. 1. 13. 오전 9:30:00");
	}
}
