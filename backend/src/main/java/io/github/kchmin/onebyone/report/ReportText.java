package io.github.kchmin.onebyone.report;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 모은 자료로 보고서 초안(마크다운)을 쓴다. 기존 앱의 report.ts에서 옮겼다.
 * 저장된 자료만 그대로 옮기므로 지어낸 내용이 들어가지 않는다.
 */
final class ReportText {

	private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s.*", Pattern.DOTALL);
	private static final Pattern NONE = Pattern.compile("^[-*]\\s*없음\\.?$");
	private static final Pattern SUMMARY = Pattern.compile("요약");
	private static final Pattern DECISIONS = Pattern.compile("결정");
	private static final Map<String, String> SPRINT_STATUS = Map.of("planned", "예정", "active", "진행 중", "done", "종료");

	private ReportText() {
	}

	/** 12.3 처럼 월과 일만 */
	static String md(LocalDate day) {
		return day.getMonthValue() + "." + day.getDayOfMonth();
	}

	private static String clock(ZonedDateTime time) {
		return "%02d:%02d".formatted(time.getHour(), time.getMinute());
	}

	/** 회의록에서 특정 제목 아래의 글만 꺼낸다. "없음"만 적힌 줄은 뺀다. */
	static List<String> section(String minutes, Pattern heading) {
		List<String> out = new ArrayList<>();
		boolean inside = false;
		for (String line : minutes.split("\n", -1)) {
			if (HEADING.matcher(line).matches()) {
				inside = heading.matcher(line).find();
				continue;
			}
			String text = line.strip();
			if (inside && !text.isEmpty() && !NONE.matcher(text).matches()) {
				out.add(text);
			}
		}
		return out;
	}

	private static String tail(ReportData.Task task, String... parts) {
		String extra = Stream
				.concat(Stream.of(parts),
						Stream.of(task.assignee() == null || task.assignee().isEmpty() ? null : "담당 " + task.assignee(),
								task.sprint() == null || task.sprint().isEmpty() ? null : "스프린트 " + task.sprint()))
				.filter(Objects::nonNull).collect(Collectors.joining(", "));
		return extra.isEmpty() ? "" : " (" + extra + ")";
	}

	private static boolean between(LocalDate day, LocalDate from, LocalDate to) {
		return day != null && !day.isBefore(from) && !day.isAfter(to);
	}

	/**
	 * @param start 기간의 첫날
	 * @param end   기간의 마지막 날
	 * @param today 오늘. 기한이 지났는지 가릴 때 쓴다.
	 * @param zone  시각을 날짜로 바꿀 때 쓰는 시간대
	 */
	static String build(LocalDate start, LocalDate end, String title, ReportData data, LocalDate today, ZoneId zone) {
		LocalDate next = end.plusDays(1);
		LocalDate nextEnd = end.plusDays(7);
		List<ReportData.Task> tasks = data.tasks();

		List<ReportData.Task> done = tasks.stream().filter(t -> "done".equals(t.status()) && t.completedAt() != null
				&& between(localDay(t.completedAt(), zone), start, end)).toList();
		List<ReportData.Task> doing = tasks.stream().filter(t -> "doing".equals(t.status())).toList();
		// 보고 기간 안에 기한이 있었고, 오늘 기준으로 이미 지난 일만 센다. (오늘이 기한인 일은 아직 지난 것이 아니다)
		List<ReportData.Task> late = tasks.stream().filter(t -> !"done".equals(t.status()) && t.dueDate() != null
				&& !t.dueDate().isAfter(end) && t.dueDate().isBefore(today)).toList();
		List<ReportData.Task> upcoming = tasks.stream().filter(t -> !"done".equals(t.status())
				&& (between(t.dueDate(), next, nextEnd) || between(t.startDate(), next, nextEnd))).toList();

		int points = done.stream().mapToInt(t -> t.points() == null ? 1 : t.points()).sum();
		List<String> out = new ArrayList<>(List.of(
				"# " + title + " (" + start.toString().replace('-', '.') + " ~ " + md(end) + ")",
				"",
				"## 요약",
				"- 완료한 일 " + done.size() + "건 (" + points + "점), 진행 중 " + doing.size() + "건, 기한이 지난 일 " + late.size() + "건",
				"- 회의 " + data.meetings().size() + "건, 일정 " + data.events().size() + "건",
				""));

		out.add("## 완료한 일");
		if (done.isEmpty()) {
			out.add("- 없음");
		}
		for (ReportData.Task t : done) {
			out.add("- " + t.title() + tail(t, "완료 " + md(localDay(t.completedAt(), zone))));
		}

		out.add("");
		out.add("## 진행 중인 일");
		if (doing.isEmpty()) {
			out.add("- 없음");
		}
		for (ReportData.Task t : doing) {
			out.add("- " + t.title() + tail(t, t.dueDate() == null ? null : "기한 " + md(t.dueDate())));
		}

		if (!late.isEmpty()) {
			out.add("");
			out.add("## 기한이 지난 일");
			for (ReportData.Task t : late) {
				out.add("- " + t.title() + tail(t, "기한 " + md(t.dueDate())));
			}
		}

		out.add("");
		out.add("## 회의");
		if (data.meetings().isEmpty()) {
			out.add("- 없음");
		}
		for (ReportData.Meeting m : data.meetings()) {
			ZonedDateTime at = m.startedAt().atZone(zone);
			String info = Stream
					.of(md(at.toLocalDate()) + " " + clock(at), m.place().isEmpty() ? null : m.place(),
							m.attendees() == null || m.attendees().isEmpty() ? null : "참석 " + m.attendees())
					.filter(Objects::nonNull).collect(Collectors.joining(", "));
			out.add("### " + m.title() + " (" + info + ")");
			List<String> summary = section(m.minutes(), SUMMARY);
			List<String> decisions = section(m.minutes(), DECISIONS);
			out.addAll(summary);
			if (!decisions.isEmpty()) {
				out.add("");
				out.add("결정 사항:");
				out.addAll(decisions);
			}
			if (summary.isEmpty() && decisions.isEmpty()) {
				out.add("회의록 없음");
			}
			out.add("");
		}

		if (!data.events().isEmpty()) {
			out.add("## 일정");
			for (ReportData.Event e : data.events()) {
				ZonedDateTime at = e.startsAt().atZone(zone);
				LocalDate from = at.toLocalDate();
				LocalDate until = e.endsAt() == null ? from : localDay(e.endsAt(), zone);
				String when = until.isAfter(from) ? md(from) + " ~ " + md(until)
						: e.allDay() ? md(from) : md(from) + " " + clock(at);
				out.add("- " + when + " " + e.title() + (e.location().isEmpty() ? "" : " (" + e.location() + ")"));
			}
			out.add("");
		}

		if (!data.sprints().isEmpty()) {
			out.add("## 스프린트");
			for (ReportData.Sprint s : data.sprints()) {
				long rate = s.total() == 0 ? 0 : Math.round(s.burned() * 100.0 / s.total());
				out.add("- " + s.name() + " (" + md(s.startDate()) + " ~ " + md(s.endDate()) + ", "
						+ SPRINT_STATUS.get(s.status()) + "): 완료 " + s.burned() + "점 / 전체 " + s.total() + "점 (" + rate
						+ "%), 남은 일 " + s.left() + "건");
				if (!s.goal().isBlank()) {
					out.add("  - 목표: " + s.goal().strip().replaceAll("\\s*\\n\\s*", " "));
				}
			}
			out.add("");
		}

		if (!data.blockers().isEmpty()) {
			out.add("## 막히는 점 (데일리 스크럼)");
			for (ReportData.Blocker b : data.blockers()) {
				for (String line : b.blockers().split("\n")) {
					String text = line.replaceFirst("^[-*]\\s*", "").strip();
					if (!text.isEmpty()) {
						out.add("- " + md(b.logDate()) + ": " + text);
					}
				}
			}
			out.add("");
		}

		out.add("## 이후 7일 예정 (" + md(next) + " ~ " + md(nextEnd) + ")");
		if (upcoming.isEmpty() && data.nextEvents().isEmpty()) {
			out.add("- 없음");
		}
		for (ReportData.Task t : upcoming) {
			out.add("- 할 일: " + t.title() + tail(t, t.dueDate() == null ? null : "기한 " + md(t.dueDate())));
		}
		for (ReportData.Event e : data.nextEvents()) {
			ZonedDateTime at = e.startsAt().atZone(zone);
			out.add("- 일정: " + md(at.toLocalDate()) + (e.allDay() ? "" : " " + clock(at)) + " " + e.title());
		}

		return String.join("\n", out).replaceAll("\\n{3,}", "\n\n").strip() + "\n";
	}

	private static LocalDate localDay(Instant instant, ZoneId zone) {
		return instant.atZone(zone).toLocalDate();
	}
}
