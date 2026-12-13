package io.github.kchmin.onebyone.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 글을 검색 단위(대목)로 나눈다. 기존 앱 rag.ts의 chunk와 같은 규칙이다. */
final class Chunker {

	static final int CHUNK_SIZE = 900;
	static final int CHUNK_OVERLAP = 120;

	private static final Pattern SPACES = Pattern.compile("[ \\t\\u00a0]+");
	private static final Pattern AROUND_NEWLINE = Pattern.compile(" ?\\n ?");
	private static final Pattern BLANK_LINES = Pattern.compile("\\n{3,}");
	/** 겹쳐 넣는 앞 대목의 끝에서, 잘린 첫 낱말을 버린다. */
	private static final Pattern FIRST_WORD = Pattern.compile("^\\S*\\s", Pattern.UNICODE_CHARACTER_CLASS);
	private static final Pattern EDGES = Pattern.compile("^[\\s\\uFEFF]+|[\\s\\uFEFF]+$", Pattern.UNICODE_CHARACTER_CLASS);

	private Chunker() {
	}

	/** 앞뒤의 공백을 없앤다. (자바의 strip과 달리 줄 바꾸지 않는 공백도 없앤다) */
	static String trim(String text) {
		return EDGES.matcher(text).replaceAll("");
	}

	/** 문단을 되도록 깨지 않고, 앞 대목의 끝을 조금 겹쳐 문맥이 끊기지 않게 나눈다. */
	static List<String> chunk(String text) {
		String clean = text.replaceAll("\\r\\n?", "\n");
		clean = SPACES.matcher(clean).replaceAll(" ");
		clean = AROUND_NEWLINE.matcher(clean).replaceAll("\n");
		clean = trim(BLANK_LINES.matcher(clean).replaceAll("\n\n"));
		if (clean.isEmpty()) {
			return List.of();
		}
		// 너무 긴 문단은 문장, 그래도 길면 글자 수로 자른다.
		List<String> pieces = new ArrayList<>();
		for (String para : clean.split("\n", -1)) {
			if (para.length() <= CHUNK_SIZE) {
				pieces.add(para);
				continue;
			}
			String rest = para;
			while (rest.length() > CHUNK_SIZE) {
				String window = rest.substring(0, CHUNK_SIZE);
				int cut = Math.max(Math.max(window.lastIndexOf(". "), window.lastIndexOf("다. ")),
						Math.max(window.lastIndexOf("? "), window.lastIndexOf("! ")));
				int at = cut > CHUNK_SIZE * 0.5 ? cut + 2 : CHUNK_SIZE;
				pieces.add(trim(rest.substring(0, at)));
				rest = rest.substring(at);
			}
			if (!trim(rest).isEmpty()) {
				pieces.add(trim(rest));
			}
		}
		List<String> chunks = new ArrayList<>();
		String current = "";
		for (String piece : pieces) {
			if (!current.isEmpty() && current.length() + piece.length() + 1 > CHUNK_SIZE) {
				chunks.add(current);
				String overlap = current.substring(Math.max(0, current.length() - CHUNK_OVERLAP));
				current = FIRST_WORD.matcher(overlap).replaceFirst("");
			}
			current = current.isEmpty() ? piece : current + "\n" + piece;
		}
		if (!trim(current).isEmpty()) {
			chunks.add(current);
		}
		return chunks.stream().map(Chunker::trim).filter(chunk -> !chunk.isEmpty()).toList();
	}
}
