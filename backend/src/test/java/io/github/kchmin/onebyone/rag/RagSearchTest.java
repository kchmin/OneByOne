package io.github.kchmin.onebyone.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.rag.RagSearch.Indexed;
import io.github.kchmin.onebyone.rag.RagSearch.Row;

class RagSearchTest {

	private static Row doc(int id, String title, String text) {
		return new Row(id, id * 10, "", text, title, "doc", null);
	}

	private static List<RagSource> rank(List<Row> rows, String query) {
		return RagSearch.rank(rows, RagSearch.tokens(query).stream().distinct().toList(), new HashMap<>());
	}

	@Test
	@DisplayName("낱말: 영문·숫자는 단어 그대로(한 글자 영문은 버림), 한글은 두 글자씩 묶는다")
	void tokens() {
		assertThat(RagSearch.tokens("환불 규정은 A4 용지 2장, API v2를 봐")).containsExactly("환불", "규정", "정은", "a4", "용지", "2", "장", "api",
				"v2", "를", "봐");
		assertThat(RagSearch.tokens("a B 7 ㅋㅋ !? 漢字")).containsExactly("7");
		assertThat(RagSearch.tokens("")).isEmpty();
	}

	@Test
	@DisplayName("질문의 낱말이 든 대목만, 잘 맞는 것부터 번호를 붙여 돌려준다")
	void rank_순서() {
		List<Row> rows = List.of(doc(1, "식당 안내", "구내식당은 11시 30분에 연다."),
				doc(2, "환불 규정", "환불은 구매한 날부터 7일 이내에 할 수 있다. 환불할 때는 영수증이 있어야 한다."),
				doc(3, "교환 규정", "교환은 14일 이내에 할 수 있다. 환불과 달리 영수증이 없어도 된다."));

		List<RagSource> found = rank(rows, "환불");

		assertThat(found).extracting(RagSource::title).containsExactly("환불 규정", "교환 규정");
		assertThat(found).extracting(RagSource::n).containsExactly(1, 2);
		assertThat(found.get(0).docId()).isEqualTo(20);
		assertThat(found.get(0).kind()).isEqualTo("doc");
		assertThat(found.get(0).text()).startsWith("환불은 구매한 날부터");
		// 질문의 낱말이 많이 겹치는 대목이 있으면, 조금 겹치는 대목은 한참 못 미쳐 빠진다.
		assertThat(rank(rows, "환불은 며칠 안에 돼?")).extracting(RagSource::title).containsExactly("환불 규정");
	}

	@Test
	@DisplayName("문서 제목도 함께 검색된다")
	void rank_제목() {
		List<Row> rows = List.of(doc(1, "출장 규정", "숙박비는 1박 10만 원까지."), doc(2, "식당 안내", "점심은 11시 30분부터."));

		assertThat(rank(rows, "출장")).extracting(RagSource::title).containsExactly("출장 규정");
	}

	@Test
	@DisplayName("가장 잘 맞는 대목에 한참 못 미치는 것은 버리고, 많아도 6개까지만 돌려준다")
	void rank_버리기() {
		List<Row> rows = new java.util.ArrayList<>();
		rows.add(doc(1, "가", "연차 연차 연차 연차 연차 신청 방법"));
		rows.add(doc(2, "나", "신청 " + "다른 이야기가 아주 길게 이어진다 ".repeat(40)));
		for (int i = 3; i <= 12; i++) {
			rows.add(doc(i, "문서 " + i, "연차 연차 연차 휴가 " + i));
		}
		for (int i = 13; i <= 40; i++) {
			rows.add(doc(i, "채움 " + i, "관계없는 내용 " + i));
		}

		List<RagSource> found = rank(rows, "연차");

		assertThat(found).hasSize(6);
		assertThat(found).extracting(RagSource::n).containsExactly(1, 2, 3, 4, 5, 6);
		// 점수가 같으면 먼저 읽은 대목이 앞에 온다.
		assertThat(found).extracting(RagSource::title).doesNotContain("나", "채움 13");
		// "신청"이 한 번 나올 뿐인 긴 대목은 가장 잘 맞는 대목에 한참 못 미쳐 빠진다.
		List<Row> few = rows.stream().filter(row -> row.id() <= 2 || row.id() >= 13).toList();
		assertThat(rank(few, "연차 신청")).extracting(RagSource::title).containsExactly("가");
		assertThat(rank(few, "신청")).extracting(RagSource::title).containsExactly("가");
	}

	@Test
	@DisplayName("맞는 대목이 없거나 대목이 하나도 없으면 빈 목록")
	void rank_없음() {
		assertThat(rank(List.of(doc(1, "가", "환불 규정")), "주차")).isEmpty();
		assertThat(rank(List.of(), "환불")).isEmpty();
	}

	@Test
	@DisplayName("한 번 센 대목은 다시 쓰고, 제목이 바뀌면 다시 센다. 회의록·메모의 대목은 담아 두지 않는다")
	void rank_색인() {
		Map<Integer, Indexed> index = new HashMap<>();
		List<String> terms = List.of("주차");

		assertThat(RagSearch.rank(List.of(doc(1, "안내", "본문")), terms, index)).isEmpty();
		assertThat(index).containsKey(1);
		assertThat(RagSearch.rank(List.of(doc(1, "주차 안내", "본문")), terms, index)).hasSize(1);
		RagSearch.rank(List.of(new Row(-1, 0, "2026.12.1", "주차 이야기", "회의: 주간", "meeting", 7)), terms, index);
		assertThat(index).containsOnlyKeys(1);
	}
}
