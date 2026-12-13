package io.github.kchmin.onebyone.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChunkerTest {

	@Test
	@DisplayName("빈 글은 대목이 없다")
	void chunk_빈_글() {
		assertThat(Chunker.chunk("")).isEmpty();
		assertThat(Chunker.chunk(" \t\r\n\u00a0 \n")).isEmpty();
	}

	@Test
	@DisplayName("짧은 글은 대목 하나이고, 공백과 빈 줄을 정리한다")
	void chunk_정리() {
		assertThat(Chunker.chunk("  환불은  \t 7일\u00a0이내 \r\n\r\n\r\n\r\n 영수증 필요\r끝  "))
				.containsExactly("환불은 7일 이내\n\n영수증 필요\n끝");
	}

	@Test
	@DisplayName("문단을 깨지 않고 900자까지 모으고, 다음 대목은 앞 대목의 끝을 조금 겹쳐 시작한다")
	void chunk_겹침() {
		String p1 = "가".repeat(299) + "1";
		String p2 = "낱말 ".repeat(99) + "끝2";
		String p3 = "다".repeat(299) + "3";
		String p4 = "라".repeat(299) + "4";

		List<String> chunks = Chunker.chunk(String.join("\n", p1, p2, p3, p4));

		assertThat(chunks).hasSize(2);
		assertThat(chunks.get(0)).isEqualTo(p1 + "\n" + p2);
		// 앞 대목의 마지막 120자에서 잘린 첫 낱말을 버린 것으로 시작한다.
		String overlap = chunks.get(1).substring(0, chunks.get(1).indexOf('\n'));
		assertThat(overlap).startsWith("낱말 ").endsWith("끝2").hasSizeLessThan(120).hasSizeGreaterThan(100);
		assertThat(chunks.get(0)).endsWith(overlap);
		assertThat(chunks.get(1)).isEqualTo(overlap + "\n" + p3 + "\n" + p4);
	}

	@Test
	@DisplayName("끊을 곳이 없는 긴 문단은 900자씩 자른다")
	void chunk_긴_문단() {
		List<String> chunks = Chunker.chunk("가".repeat(2000));

		// 둘째부터는 앞 대목의 끝 120자와 줄바꿈이 앞에 붙는다.
		assertThat(chunks).extracting(String::length).containsExactly(900, 120 + 1 + 900, 120 + 1 + 200);
	}

	@Test
	@DisplayName("긴 문단은 되도록 문장이 끝나는 곳에서 자른다")
	void chunk_문장() {
		List<String> chunks = Chunker.chunk("문장입니다. ".repeat(200));

		assertThat(chunks).hasSizeGreaterThan(1).allMatch(chunk -> chunk.endsWith("문장입니다."));
		// 900자 안에서 마지막으로 문장이 끝나는 곳: 128번째 문장 뒤
		assertThat(chunks.get(0)).isEqualTo(Chunker.trim("문장입니다. ".repeat(128)));
	}

	@Test
	@DisplayName("문장이 끝나는 곳이 앞쪽 절반에만 있으면 900자에서 자른다")
	void chunk_앞쪽에만_문장() {
		List<String> chunks = Chunker.chunk("짧은 문장. " + "가".repeat(1500));

		assertThat(chunks.get(0)).hasSize(900).startsWith("짧은 문장. 가");
	}
}
