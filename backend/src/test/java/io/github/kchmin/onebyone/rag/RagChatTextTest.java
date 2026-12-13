package io.github.kchmin.onebyone.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RagChatTextTest {

	private static final List<RagSource> SOURCES = List.of(new RagSource(1, 3, "doc", null, "환불 규정.pdf", "2쪽", "환불은 7일 이내"),
			new RagSource(2, 0, "meeting", 9, "회의: 주간 회의", "2026.12.7", "환불 기간을 늘리기로 했다"),
			new RagSource(3, 0, "memo", 4, "메모: 환불 문의", "", "환불 문의는 고객센터로"));

	@Test
	@DisplayName("검색 범위의 이름")
	void scope() {
		assertThat(RagChatService.scope("*")).isEqualTo("전체 문서와 회의록, 메모");
		assertThat(RagChatService.scope("@meetings")).isEqualTo("회의록");
		assertThat(RagChatService.scope("@memos")).isEqualTo("메모");
		assertThat(RagChatService.scope("인사 규정")).isEqualTo("\"인사 규정\" 분류");
		assertThat(RagChatService.scope("")).isEqualTo("\"미분류\" 분류");
	}

	@Test
	@DisplayName("모델에 보내는 글: 범위, 번호 붙인 자료, 질문. 이전 대화가 없으면 그 칸은 없다")
	void prompt() {
		assertThat(RagChatService.prompt("\"규정\" 분류", SOURCES, List.of(), "환불은 며칠?")).isEqualTo("""
				[검색 범위] "규정" 분류

				[자료]
				[1] 문서: 환불 규정.pdf (2쪽)
				환불은 7일 이내

				[2] 문서: 회의: 주간 회의 (2026.12.7)
				환불 기간을 늘리기로 했다

				[3] 문서: 메모: 환불 문의
				환불 문의는 고객센터로

				[질문]
				환불은 며칠?""");
	}

	@Test
	@DisplayName("모델에 보내는 글: 이전 대화는 한 줄씩, 600자까지만 넣는다")
	void prompt_이전_대화() {
		List<RagMessageResponse> history = List.of(
				new RagMessageResponse(1, "규정", "user", "환불은 며칠?", List.of(), Instant.EPOCH),
				new RagMessageResponse(2, "규정", "assistant", "가".repeat(700), List.of(), Instant.EPOCH));

		String prompt = RagChatService.prompt("전체 문서와 회의록, 메모", SOURCES.subList(0, 1), history, "교환은?");

		assertThat(prompt).contains("환불은 7일 이내\n\n[이전 대화]\n사용자: 환불은 며칠?\n도우미: " + "가".repeat(600) + "\n\n[질문]\n교환은?");
	}

	@Test
	@DisplayName("근거: 답에서 인용한 자료만 남긴다")
	void shown_인용() {
		assertThat(RagChatService.shown("7일 이내입니다 [1]. 고객센터로 문의하세요 [3][3].", SOURCES)).extracting(RagSource::n)
				.containsExactly(1, 3);
		assertThat(RagChatService.shown("7일 이내입니다 [02] [9] [99999999999999999999].", SOURCES)).extracting(RagSource::n)
				.containsExactly(2);
	}

	@Test
	@DisplayName("근거: 인용 표시가 없으면 찾은 자료를 모두 보여 주고, 찾지 못했다는 답에는 붙이지 않는다")
	void shown_인용_없음() {
		assertThat(RagChatService.shown("7일 이내입니다.", SOURCES)).isEqualTo(SOURCES);
		assertThat(RagChatService.shown("등록된 문서에서 찾지 못했습니다.", SOURCES)).isEmpty();
		assertThat(RagChatService.shown("등록된 문서에서 찾지 못했습니다. 다만 환불은 7일 이내입니다 [1].", SOURCES)).extracting(RagSource::n)
				.containsExactly(1);
		// 없는 번호만 인용한 답
		assertThat(RagChatService.shown("7일입니다 [7].", SOURCES)).isEqualTo(SOURCES);
	}
}
