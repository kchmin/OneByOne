package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.meeting.MinutesTasks.Item;

class MinutesTasksTest {

	@Test
	@DisplayName("할 일 항목에서 담당자, 할 일, 기한을 읽는다")
	void parse() {
		String minutes = """
				## 요약
				- 김민수: 요약의 항목은 할 일이 아니다

				## 할 일
				- 김민수: 견적서 보내기 (기한: 다음 주 화요일)
				- **이영희 과장**: 자료 정리
				- 회의실 예약 확인
				* 박철수：전각 쌍점도 읽는다 (기한： 금요일)
				- 주소 https://example.com 확인하기
				일반 문장은 건너뛴다

				## 기타
				- 최영수: 여기는 할 일이 아니다""";

		assertThat(MinutesTasks.parse(minutes)).containsExactly(new Item("견적서 보내기", "김민수", "기한: 다음 주 화요일"),
				new Item("자료 정리", "이영희 과장", ""), new Item("회의실 예약 확인", "", ""),
				new Item("전각 쌍점도 읽는다", "박철수", "기한: 금요일"),
				// 기존 앱과 같다: 쌍점 앞이 20자 이내면 담당자로 본다.
				new Item("//example.com 확인하기", "주소 https", ""));
	}

	@Test
	@DisplayName("\"없음\"과 빈 항목은 할 일이 아니다. 제목 단계가 달라도 \"할 일\"이 들어 있으면 읽는다")
	void parse_없음() {
		assertThat(MinutesTasks.parse("## 할 일\n- 없음\n- 없음.\n- \n- **  **\n")).isEmpty();
		assertThat(MinutesTasks.parse("### 4. 할일 목록\n- 보고서 쓰기\n#### 다음 회의\n- 다음 주")).containsExactly(
				new Item("보고서 쓰기", "", ""));
		assertThat(MinutesTasks.parse("")).isEmpty();
		assertThat(MinutesTasks.parse("할 일\n- 제목 표시가 없으면 읽지 않는다")).isEmpty();
	}
}
