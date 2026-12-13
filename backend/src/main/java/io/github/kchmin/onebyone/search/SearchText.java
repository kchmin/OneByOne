package io.github.kchmin.onebyone.search;

import java.util.Locale;
import java.util.regex.Pattern;

/** 검색 결과에 보여 줄 글을 다듬는다. 기존 앱의 search.ts에 있던 규칙을 그대로 옮겼다. */
final class SearchText {

	private static final Pattern TAG = Pattern.compile("<[^>]*>");
	private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
	/** 미리보기에서 찾은 말 앞뒤로 보여 주는 글자 수 */
	private static final int BEFORE = 30;
	private static final int AFTER = 60;
	private static final int PLAIN_LENGTH = 90;

	private SearchText() {
	}

	/** 서식 태그를 빼고 글자만 남긴다. */
	static String stripTags(String text) {
		String plain = TAG.matcher(text).replaceAll(" ").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
				.replace("&amp;", "&");
		return SPACES.matcher(plain).replaceAll(" ").strip();
	}

	static boolean has(String text, String query) {
		return text != null && lower(stripTags(text)).contains(lower(query));
	}

	/** 찾은 말 앞뒤를 잘라 미리보기를 만든다. */
	static String snippet(String text, String query) {
		String clean = stripTags(text);
		int at = lower(clean).indexOf(lower(query));
		if (at < 0) {
			return head(clean);
		}
		int start = Math.max(0, at - BEFORE);
		int end = Math.min(clean.length(), at + query.length() + AFTER);
		return (start > 0 ? "…" : "") + clean.substring(start, end) + (end < clean.length() ? "…" : "");
	}

	/** 앞부분만 */
	static String head(String clean) {
		return clean.substring(0, Math.min(clean.length(), PLAIN_LENGTH));
	}

	/** LIKE에 넣을 수 있게 특수 문자를 글자 그대로 찾도록 바꾼다. */
	static String likePattern(String query) {
		return "%" + query.replaceAll("[\\\\%_]", "\\\\$0") + "%";
	}

	private static String lower(String text) {
		return text.toLowerCase(Locale.ROOT);
	}
}
