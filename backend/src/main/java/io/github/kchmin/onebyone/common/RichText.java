package io.github.kchmin.onebyone.common;

import java.util.Locale;
import java.util.regex.Matcher;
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

	/** 첫 줄(할 일 제목)과 나머지(할 일 메모) */
	public record Split(String title, String rest) {
	}

	private static final String BLOCK = "div|p|li|ul|ol";
	private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;
	private static final Pattern LEADING_OPENERS = Pattern.compile("^(\\s*<(" + BLOCK + ")\\b[^>]*>)+", FLAGS);
	private static final Pattern LINE_BREAK = Pattern.compile("<br\\s*/?>|</?(" + BLOCK + ")\\b[^>]*>", FLAGS);
	private static final Pattern LEADING_CLOSERS = Pattern.compile("^(\\s*(</(" + BLOCK + ")>|<br\\s*/?>))+", FLAGS);
	private static final Pattern TAG = Pattern.compile("<[^>]*>");
	private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
	private static final Pattern EDGE_SPACES = Pattern.compile("^[\\s\\uFEFF]+|[\\s\\uFEFF]+$",
			Pattern.UNICODE_CHARACTER_CLASS);

	/** 메모지 내용을 첫 줄(할 일 제목)과 나머지(할 일 메모)로 나눈다. */
	public static Split splitFirstLine(String content) {
		if (!hasTag(content)) {
			String text = trim(content);
			int at = text.indexOf('\n');
			return at < 0 ? new Split(text, "") : new Split(trim(text.substring(0, at)), trim(text.substring(at + 1)));
		}
		// 맨 앞의 줄 단위 여는 태그는 건너뛰고, 처음 나오는 줄바꿈 지점에서 자른다.
		String body = LEADING_OPENERS.matcher(content).replaceFirst("");
		Matcher breakAt = LINE_BREAK.matcher(body);
		if (!breakAt.find()) {
			return new Split(stripTags(body), "");
		}
		String title = stripTags(body.substring(0, breakAt.start()));
		String tag = breakAt.group();
		String rest = body.substring(breakAt.end());
		// 줄을 여는 태그에서 잘랐으면 그 태그는 나머지 쪽에 남긴다.
		String lower = tag.toLowerCase(Locale.ROOT);
		if (!lower.startsWith("<br") && !lower.startsWith("</")) {
			rest = tag + rest;
		}
		rest = LEADING_CLOSERS.matcher(rest).replaceFirst("");
		rest = trim(dropDanglingClosers(rest));
		return new Split(title, stripTags(rest).isEmpty() ? "" : rest);
	}

	private static String trim(String text) {
		return EDGE_SPACES.matcher(text).replaceAll("");
	}

	private static String decodeEntities(String text) {
		return text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
				.replace("&#39;", "'").replace("&amp;", "&");
	}

	/** 태그를 빼고 글자만 남긴다. */
	public static String stripTags(String html) {
		return trim(SPACES.matcher(decodeEntities(TAG.matcher(html).replaceAll(""))).replaceAll(" "));
	}

	/** 여는 태그보다 닫는 태그가 많으면 남는 닫는 태그를 뒤에서부터 지운다. */
	private static String dropDanglingClosers(String html) {
		String out = html;
		for (String tag : new String[] { "div", "p", "li", "ul", "ol", "span", "b", "i", "u", "s" }) {
			long opens = Pattern.compile("<" + tag + "\\b[^>]*>", Pattern.CASE_INSENSITIVE).matcher(out).results().count();
			String closer = "</" + tag + ">";
			long closes = Pattern.compile(closer, Pattern.CASE_INSENSITIVE).matcher(out).results().count();
			while (closes > opens) {
				int at = out.toLowerCase(Locale.ROOT).lastIndexOf(closer);
				if (at < 0) {
					break;
				}
				out = out.substring(0, at) + out.substring(at + closer.length());
				closes--;
			}
		}
		return out;
	}
}
