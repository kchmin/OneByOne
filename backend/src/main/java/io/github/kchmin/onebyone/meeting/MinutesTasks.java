package io.github.kchmin.onebyone.meeting;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 회의록의 "할 일" 항목을 읽어 낸다. 기존 앱의 parseMinutesTasks를 옮겼다. */
final class MinutesTasks {

	/**
	 * 회의록에서 읽은 할 일 하나.
	 *
	 * @param notes 기한이 적혀 있으면 "기한: …"
	 */
	record Item(String title, String assignee, String notes) {
	}

	private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s.*");
	private static final Pattern TASKS = Pattern.compile("할\\s*일");
	private static final Pattern BULLET = Pattern.compile("^\\s*[-*]\\s+(.+)$");
	private static final Pattern NONE = Pattern.compile("^없음\\.?$");
	private static final Pattern DUE = Pattern.compile("\\s*\\(기한\\s*[:：]\\s*([^)]+)\\)\\s*$");
	private static final Pattern WHO = Pattern.compile("^([^:：()]{1,20}?)\\s*[:：]\\s*(.+)$");

	private MinutesTasks() {
	}

	/** "- 이름: 할 일 (기한: …)" 형식을 이해한다. */
	static List<Item> parse(String minutes) {
		List<Item> found = new ArrayList<>();
		boolean inTasks = false;
		for (String raw : minutes.split("\n")) {
			if (HEADING.matcher(raw).matches()) {
				inTasks = TASKS.matcher(raw).find();
				continue;
			}
			if (!inTasks) {
				continue;
			}
			Matcher item = BULLET.matcher(raw);
			if (!item.matches()) {
				continue;
			}
			String text = item.group(1).replace("**", "").strip();
			if (text.isEmpty() || NONE.matcher(text).matches()) {
				continue;
			}
			String notes = "";
			Matcher due = DUE.matcher(text);
			if (due.find()) {
				notes = "기한: " + due.group(1).strip();
				text = text.substring(0, due.start()).strip();
			}
			String assignee = "";
			Matcher who = WHO.matcher(text);
			if (who.matches()) {
				assignee = who.group(1).strip();
				text = who.group(2).strip();
			}
			if (!text.isEmpty()) {
				found.add(new Item(text, assignee, notes));
			}
		}
		return found;
	}
}
