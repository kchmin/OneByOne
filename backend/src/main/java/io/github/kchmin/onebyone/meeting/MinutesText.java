package io.github.kchmin.onebyone.meeting;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 회의록 글을 다듬는 함수들. 기존 앱의 minutes.ts에서 옮겼다. */
final class MinutesText {

	private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s.*");
	private static final Pattern TASKS = Pattern.compile("할\\s*일");
	private static final Pattern NO_DUE = Pattern
			.compile("\\s*\\(기한\\s*[:：]\\s*(없음|미정|언급\\s*없음|해당\\s*없음|-)\\s*\\)");
	private static final Pattern ASSIGNED = Pattern
			.compile("^(\\s*[-*]\\s+)(?:\\*\\*)?([^:：()]{1,20}?)(?:\\*\\*)?\\s*[:：]\\s*(.+)$");

	private MinutesText() {
	}

	/** 녹음 안의 위치를 mm:ss (한 시간이 넘으면 h:mm:ss)로 적는다. */
	static String formatClock(long ms) {
		long total = Math.max(0, ms / 1000);
		long h = total / 3600;
		long m = (total % 3600) / 60;
		long s = total % 60;
		return h > 0 ? "%d:%02d:%02d".formatted(h, m, s) : "%02d:%02d".formatted(m, s);
	}

	/**
	 * 모델이 지어낸 담당자 이름과 기한을 걷어 낸다.
	 * "할 일" 항목의 담당자가 발언 기록이나 참석자 어디에도 없는 이름이면 이름을 지우고,
	 * "기한: 없음"처럼 내용 없는 기한 표기도 지운다.
	 *
	 * @param known 참석자, 발언자 이름, 발언 기록을 모은 글
	 */
	static String removeInventedAssignees(String minutes, String known) {
		boolean inTasks = false;
		String[] lines = minutes.split("\n", -1);
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i];
			if (HEADING.matcher(line).matches()) {
				inTasks = TASKS.matcher(line).find();
				continue;
			}
			if (!inTasks) {
				continue;
			}
			String out = NO_DUE.matcher(line).replaceAll("");
			Matcher m = ASSIGNED.matcher(out);
			if (m.matches()) {
				// "김민수 과장"처럼 직함이 붙어도 이름 부분으로 확인한다.
				String name = m.group(2).strip().split("\\s+")[0];
				if (name.startsWith("담당자") || (!name.isEmpty() && !known.contains(name))) {
					out = m.group(1) + m.group(3);
				}
			}
			lines[i] = out;
		}
		return String.join("\n", lines);
	}

	/** 모델이 글을 코드 블록으로 감쌌으면 벗긴다. */
	static String stripFences(String text) {
		return text.replaceFirst("(?i)^```[a-z]*\\s*\\n", "").replaceFirst("\\n```\\s*$", "").strip();
	}
}
