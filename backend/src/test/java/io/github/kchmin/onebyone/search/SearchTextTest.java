package io.github.kchmin.onebyone.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SearchTextTest {

	@Test
	@DisplayName("서식 태그와 문자 참조를 빼고 빈칸을 하나로 줄인다")
	void stripTags_글자만() {
		assertThat(SearchText.stripTags("<p>첫 줄</p><p>둘째&nbsp;줄 <b>굵게</b></p>")).isEqualTo("첫 줄 둘째 줄 굵게");
		assertThat(SearchText.stripTags("a &lt; b &amp;&amp; c &gt; d")).isEqualTo("a < b && c > d");
		assertThat(SearchText.stripTags("  줄\n바꿈  ")).isEqualTo("줄 바꿈");
	}

	@Test
	@DisplayName("찾은 말 앞 30자, 뒤 60자를 보여 주고 잘린 쪽에 말줄임표를 붙인다")
	void snippet_앞뒤를_자른다() {
		String text = "가".repeat(40) + "찾을말" + "나".repeat(70);

		assertThat(SearchText.snippet(text, "찾을말")).isEqualTo("…" + "가".repeat(30) + "찾을말" + "나".repeat(60) + "…");
		assertThat(SearchText.snippet("짧은 글에서 찾을말 하나", "찾을말")).isEqualTo("짧은 글에서 찾을말 하나");
	}

	@Test
	@DisplayName("대소문자를 가리지 않고, 태그 안의 글자는 찾지 않는다")
	void snippet_대소문자와_태그() {
		assertThat(SearchText.snippet("<span style=\"color:red\">API Key</span> 확인", "api key")).isEqualTo("API Key 확인");
		assertThat(SearchText.has("<span style=\"color:red\">빨강</span>", "color")).isFalse();
		assertThat(SearchText.has("<b>Color</b>", "color")).isTrue();
		assertThat(SearchText.has(null, "x")).isFalse();
	}

	@Test
	@DisplayName("찾은 말이 없으면 앞에서 90자만 보여 준다")
	void snippet_없으면_앞부분() {
		assertThat(SearchText.snippet("다".repeat(120), "없는말")).isEqualTo("다".repeat(90));
		assertThat(SearchText.snippet("", "없는말")).isEmpty();
	}

	@Test
	@DisplayName("LIKE의 특수 문자는 글자 그대로 찾는다")
	void likePattern_특수_문자() {
		assertThat(SearchText.likePattern("100%_완료\\")).isEqualTo("%100\\%\\_완료\\\\%");
		assertThat(SearchText.likePattern("회의")).isEqualTo("%회의%");
	}
}
