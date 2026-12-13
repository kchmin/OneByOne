package io.github.kchmin.onebyone.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.common.RichText.Split;

/** 기대값은 기존 앱의 shared/richtext.ts를 같은 입력으로 돌려 얻은 것이다. */
class RichTextTest {

	@Test
	@DisplayName("서식 없는 글은 첫 줄바꿈에서 나눈다")
	void splitFirstLine_서식_없는_글() {
		assertThat(RichText.splitFirstLine("  제목만  ")).isEqualTo(new Split("제목만", ""));
		assertThat(RichText.splitFirstLine("제목\n둘째 줄\n셋째 줄")).isEqualTo(new Split("제목", "둘째 줄\n셋째 줄"));
		assertThat(RichText.splitFirstLine("")).isEqualTo(new Split("", ""));
	}

	@Test
	@DisplayName("서식 있는 글은 첫 줄의 글자만 제목이 되고 나머지는 서식을 유지한다")
	void splitFirstLine_서식_있는_글() {
		assertThat(RichText.splitFirstLine("제목<div>본문 <b>굵게</b></div>"))
				.isEqualTo(new Split("제목", "<div>본문 <b>굵게</b></div>"));
		assertThat(RichText.splitFirstLine("<p>첫 <strong>줄</strong></p><p>둘째</p><ul><li>하나</li></ul>"))
				.isEqualTo(new Split("첫 줄", "<p>둘째</p><ul><li>하나</li></ul>"));
		assertThat(RichText.splitFirstLine("제목<br>본문")).isEqualTo(new Split("제목", "본문"));
		assertThat(RichText.splitFirstLine("<div>제목만</div>")).isEqualTo(new Split("제목만", ""));
		assertThat(RichText.splitFirstLine("<b>한 줄</b>")).isEqualTo(new Split("한 줄", ""));
	}

	@Test
	@DisplayName("목록으로 시작하면 첫 항목이 제목이 되고 남는 닫는 태그는 지운다")
	void splitFirstLine_목록으로_시작() {
		assertThat(RichText.splitFirstLine("<ul><li>하나</li><li>둘</li></ul>")).isEqualTo(new Split("하나", "<li>둘</li>"));
	}

	@Test
	@DisplayName("제목의 문자 참조는 글자로 바꾸고, 나머지가 빈 태그뿐이면 비운다")
	void splitFirstLine_문자_참조와_빈_나머지() {
		assertThat(RichText.splitFirstLine("a &lt; b &amp; c<div><br></div>")).isEqualTo(new Split("a < b & c", ""));
		assertThat(RichText.splitFirstLine("제목&nbsp;끝<p></p>")).isEqualTo(new Split("제목 끝", ""));
	}

	@Test
	@DisplayName("제목과 메모를 합쳤다가 나누면 원래대로 돌아온다")
	void joinThenSplit_왕복() {
		String joined = RichText.joinTitleAndNotes("제목 <1>", "<p>본문</p>");
		assertThat(joined).isEqualTo("제목 &lt;1&gt;<div><p>본문</p></div>");
		assertThat(RichText.splitFirstLine(joined)).isEqualTo(new Split("제목 <1>", "<div><p>본문</p></div>"));
		assertThat(RichText.splitFirstLine(RichText.joinTitleAndNotes("제목", "줄1\n줄2")))
				.isEqualTo(new Split("제목", "<div>줄1<br>줄2</div>"));
	}
}
