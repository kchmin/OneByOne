package io.github.kchmin.onebyone.stt;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 음성 인식 엔진이 돌려준 글을 다듬는다. 규칙은 기존 앱의 cleanTranscript와 같다. */
public final class Transcript {

	/** 무음이나 잡음 구간에서 Whisper가 자주 만들어 내는 가짜 문장 */
	private static final List<Pattern> HALLUCINATIONS = List.of(
			Pattern.compile("^시청해\\s*주셔서 감사합니다\\.?$"),
			Pattern.compile("^구독과 좋아요"),
			Pattern.compile("^다음 영상에서 만나요\\.?$"),
			Pattern.compile("^한글자막 by", Pattern.CASE_INSENSITIVE),
			Pattern.compile("^자막 제공"),
			Pattern.compile("^MBC 뉴스"),
			Pattern.compile("^감사합니다\\.?$"),
			Pattern.compile("^thank you\\.?$", Pattern.CASE_INSENSITIVE));

	private static final Pattern NOISE = Pattern.compile("\\[[^\\]]*\\]|\\([^)]*\\)|♪");
	private static final Pattern HAS_WORD = Pattern.compile("[\\p{L}\\p{N}]");

	private Transcript() {
	}

	/** [음악], (웃음) 같은 표시와 가짜 문장을 빼고 한 줄로 만든다. 글자나 숫자가 하나도 없으면 빈 문자열 */
	public static String clean(String raw) {
		String text = NOISE.matcher(raw == null ? "" : raw).replaceAll(" ").lines().map(String::strip)
				.filter(line -> !line.isEmpty() && HALLUCINATIONS.stream().noneMatch(p -> p.matcher(line).find()))
				.collect(Collectors.joining(" ")).replaceAll("\\s+", " ").strip();
		return HAS_WORD.matcher(text).find() ? text : "";
	}
}
