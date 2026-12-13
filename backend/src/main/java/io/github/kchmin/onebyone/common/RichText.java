package io.github.kchmin.onebyone.common;

import java.util.regex.Pattern;

/** 메모지 내용(서식 있는 글)과 할 일(제목 + 메모)을 서로 바꾼다. 기존 앱의 shared/richtext.ts와 같다. */
public final class RichText {

	private static final Pattern HAS_TAG = Pattern.compile("</?[a-z][^>]*>", Pattern.CASE_INSENSITIVE);

	private RichText() {
	}

	public static boolean hasTag(String text) {
		return HAS_TAG.matcher(text).find();
	}

	public static String escapeHtml(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/** 할 일의 제목과 메모를 메모지 내용으로 합친다. */
	public static String joinTitleAndNotes(String title, String notes) {
		String head = escapeHtml(title);
		if (notes == null || notes.isBlank()) {
			return head;
		}
		String body = hasTag(notes) ? notes : escapeHtml(notes).replaceAll("\r?\n", "<br>");
		return head + "<div>" + body + "</div>";
	}
}
