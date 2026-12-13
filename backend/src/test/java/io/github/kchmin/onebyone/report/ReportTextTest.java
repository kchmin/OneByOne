package io.github.kchmin.onebyone.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.report.ReportData.Blocker;
import io.github.kchmin.onebyone.report.ReportData.Event;
import io.github.kchmin.onebyone.report.ReportData.Meeting;
import io.github.kchmin.onebyone.report.ReportData.Sprint;
import io.github.kchmin.onebyone.report.ReportData.Task;

class ReportTextTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final LocalDate START = LocalDate.of(2031, 3, 3);
	private static final LocalDate END = LocalDate.of(2031, 3, 9);
	private static final ReportData EMPTY = new ReportData(List.of(), List.of(), List.of(), List.of(), List.of(),
			List.of());

	private static LocalDate day(int dayOfMonth) {
		return LocalDate.of(2031, 3, dayOfMonth);
	}

	private static Task task(String title, String status, LocalDate start, LocalDate due, String completedAt) {
		return new Task(title, status, "", start, due, null, completedAt == null ? null : Instant.parse(completedAt),
				null);
	}

	@Test
	@DisplayName("기간의 완료한 일, 진행 중인 일, 회의, 일정, 스프린트, 막히는 점, 이후 예정을 기존 앱과 같은 모양으로 쓴다")
	void build() {
		ReportData data = new ReportData(
				List.of(new Task("견적서 보내기", "done", "김민수", null, day(5), 3, Instant.parse("2031-03-04T02:00:00Z"),
						"3월 1주"),
						task("지난달 끝낸 일", "done", null, null, "2031-02-27T02:00:00Z"),
						// 서울 시각으로 3월 9일 23시 59분과 3월 10일 0시
						task("자정 직전 완료", "done", null, null, "2031-03-09T14:59:00Z"),
						task("다음 날 완료", "done", null, null, "2031-03-09T15:00:00Z"),
						task("화면 설계", "doing", null, day(12), null),
						task("기한 없는 진행", "doing", null, null, null),
						new Task("늦은 일", "todo", "이영희", null, day(6), null, null, null),
						task("다음 주 시작", "todo", day(11), null, null),
						task("한참 뒤의 일", "todo", null, day(20), null)),
				List.of(new Meeting("주간 회의", "3층", Instant.parse("2031-03-04T01:30:00Z"),
						"## 요약\n견적서를 논의했다.\n\n## 결정 사항\n- 화요일까지 보낸다.\n- 없음\n\n## 할 일\n- 김민수: 견적서", "김민수, 이영희"),
						new Meeting("빈 회의", "", Instant.parse("2031-03-05T05:00:00Z"), "", null)),
				List.of(new Event("워크숍", "제주", Instant.parse("2031-03-06T00:00:00Z"), Instant.parse("2031-03-07T09:00:00Z"),
						false),
						new Event("점심 약속", "", Instant.parse("2031-03-05T03:00:00Z"), Instant.parse("2031-03-05T04:00:00Z"),
								false),
						new Event("휴가", "", Instant.parse("2031-03-07T15:00:00Z"), null, true)),
				List.of(new Event("발표", "", Instant.parse("2031-03-11T05:00:00Z"), null, false),
						new Event("창립 기념일", "", Instant.parse("2031-03-11T15:00:00Z"), null, true)),
				List.of(new Sprint("3월 1주", "견적 마무리\n  검수 준비", "active", day(3), day(14), 8, 3, 2)),
				List.of(new Blocker(day(4), "- 서버 권한 대기\n\n* 디자인 미정")));

		String report = ReportText.build(START, END, "주간 업무 보고", data, day(10), SEOUL);

		assertThat(report).isEqualTo("""
				# 주간 업무 보고 (2031.03.03 ~ 3.9)

				## 요약
				- 완료한 일 2건 (4점), 진행 중 2건, 기한이 지난 일 1건
				- 회의 2건, 일정 3건

				## 완료한 일
				- 견적서 보내기 (완료 3.4, 담당 김민수, 스프린트 3월 1주)
				- 자정 직전 완료 (완료 3.9)

				## 진행 중인 일
				- 화면 설계 (기한 3.12)
				- 기한 없는 진행

				## 기한이 지난 일
				- 늦은 일 (기한 3.6, 담당 이영희)

				## 회의
				### 주간 회의 (3.4 10:30, 3층, 참석 김민수, 이영희)
				견적서를 논의했다.

				결정 사항:
				- 화요일까지 보낸다.

				### 빈 회의 (3.5 14:00)
				회의록 없음

				## 일정
				- 3.6 ~ 3.7 워크숍 (제주)
				- 3.5 12:00 점심 약속
				- 3.8 휴가

				## 스프린트
				- 3월 1주 (3.3 ~ 3.14, 진행 중): 완료 3점 / 전체 8점 (38%), 남은 일 2건
				  - 목표: 견적 마무리 검수 준비

				## 막히는 점 (데일리 스크럼)
				- 3.4: 서버 권한 대기
				- 3.4: 디자인 미정

				## 이후 7일 예정 (3.10 ~ 3.16)
				- 할 일: 화면 설계 (기한 3.12)
				- 할 일: 다음 주 시작
				- 일정: 3.11 14:00 발표
				- 일정: 3.12 창립 기념일
				""");
	}

	@Test
	@DisplayName("자료가 없으면 항목마다 없음이라고 쓰고, 일정·스프린트·막히는 점은 제목도 쓰지 않는다")
	void build_자료_없음() {
		String report = ReportText.build(START, END, "업무 보고", EMPTY, day(10), SEOUL);

		// 회의의 "없음" 다음에 빈 줄이 없는 것은 기존 앱과 같다.
		assertThat(report).isEqualTo("""
				# 업무 보고 (2031.03.03 ~ 3.9)

				## 요약
				- 완료한 일 0건 (0점), 진행 중 0건, 기한이 지난 일 0건
				- 회의 0건, 일정 0건

				## 완료한 일
				- 없음

				## 진행 중인 일
				- 없음

				## 회의
				- 없음
				## 이후 7일 예정 (3.10 ~ 3.16)
				- 없음
				""");
	}

	@Test
	@DisplayName("기한이 지난 일: 오늘이 기한인 일은 세지 않고, 기간 뒤가 기한인 일도 세지 않는다")
	void build_기한이_지난_일() {
		ReportData data = new ReportData(List.of(task("어제가 기한", "todo", null, day(8), null),
				task("오늘이 기한", "doing", null, day(9), null), task("끝낸 일", "done", null, day(4), "2031-03-04T02:00:00Z"),
				task("기간 뒤가 기한", "todo", null, day(10), null)), List.of(), List.of(), List.of(), List.of(), List.of());

		String onLastDay = ReportText.build(START, END, "업무 보고", data, day(9), SEOUL);
		assertThat(onLastDay).contains("기한이 지난 일 1건").contains("## 기한이 지난 일\n- 어제가 기한 (기한 3.8)\n\n## 회의");

		// 한참 뒤에 지난 기간의 보고서를 만들어도, 그 기간 안에 기한이 있던 일만 센다.
		String later = ReportText.build(START, END, "업무 보고", data, day(20), SEOUL);
		assertThat(later).contains("## 기한이 지난 일\n- 어제가 기한 (기한 3.8)\n- 오늘이 기한 (기한 3.9)\n\n## 회의");
	}

	@Test
	@DisplayName("스프린트: 일이 없으면 0%, 모르는 줄바꿈이 섞인 목표는 한 줄로")
	void build_스프린트() {
		ReportData data = new ReportData(List.of(), List.of(), List.of(), List.of(),
				List.of(new Sprint("빈 스프린트", "  ", "planned", day(9), day(15), 0, 0, 0),
						new Sprint("끝난 스프린트", "배포", "done", day(1), day(3), 3, 2, 1)),
				List.of());

		assertThat(ReportText.build(START, END, "업무 보고", data, day(10), SEOUL)).contains("""
				## 스프린트
				- 빈 스프린트 (3.9 ~ 3.15, 예정): 완료 0점 / 전체 0점 (0%), 남은 일 0건
				- 끝난 스프린트 (3.1 ~ 3.3, 종료): 완료 2점 / 전체 3점 (67%), 남은 일 1건
				  - 목표: 배포

				## 이후 7일 예정""");
	}

	@Test
	@DisplayName("회의록에서 제목 아래의 글만 꺼낸다")
	void section() {
		String minutes = "# 회의록\n머리말\n## 요약\r\n첫 줄\n\n  둘째 줄  \n- 없음\n* 없음.\n### 결정 사항\n- 결정 하나\n## 할 일\n- 없음";

		assertThat(ReportText.section(minutes, Pattern.compile("요약"))).containsExactly("첫 줄", "둘째 줄");
		assertThat(ReportText.section(minutes, Pattern.compile("결정"))).containsExactly("- 결정 하나");
		assertThat(ReportText.section(minutes, Pattern.compile("할 일"))).isEmpty();
		assertThat(ReportText.section("", Pattern.compile("요약"))).isEmpty();
		// "#"만 있고 띄어 쓰지 않은 줄은 제목이 아니다.
		assertThat(ReportText.section("## 요약\n#태그 줄", Pattern.compile("요약"))).containsExactly("#태그 줄");
	}
}
