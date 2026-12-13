package io.github.kchmin.onebyone.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.common.BadRequestException;

class MailPromptTest {

	@Test
	@DisplayName("기본 조건: 기존 앱과 글자 하나까지 같은 지시문")
	void system_기본() {
		String system = MailPrompt.system(new MailRequest("원문", "polite", "none", "same", "ko", null));

		assertThat(system).isEqualTo("""
				당신은 업무 메일을 다듬는 담당자입니다. [원문]을 아래 조건에 맞는 메일로 다시 씁니다.

				조건:
				- 말투: 격식을 갖춘 정중한 말투. 공손한 높임말을 쓰고 요청은 부드럽게 표현한다.
				- 분량은 원문과 비슷하게 맞춘다.
				- 결과는 한국어로 쓴다.

				규칙:
				- 원문에 있는 사실(날짜, 시간, 숫자, 이름, 요청 사항)은 빠뜨리거나 바꾸지 않습니다.
				- 원문에 없는 사실, 약속, 사유를 지어내지 않습니다.
				- 받는 사람이나 보내는 사람의 이름이 원문에 없으면 이름을 만들어 넣지 않습니다.
				- 설명이나 머리말 없이 아래 형식의 결과만 출력합니다.

				형식:
				제목: (한 줄 제목)

				(메일 본문)""");
	}

	@Test
	@DisplayName("받는 사람, 분량, 영어, 추가 요청을 고르면 조건에 줄이 더해진다")
	void system_모든_조건() {
		String system = MailPrompt.system(new MailRequest("원문", "firm", "customer", "shorter", "en", "  회신 기한을 강조  "));

		assertThat(system).contains("""
				조건:
				- 말투: 단호하고 분명한 말투. 예의는 지키되 요구 사항과 기한을 돌려 말하지 않는다.
				- 받는 사람은 고객이다.
				- 원문보다 짧게 줄인다.
				- 결과는 자연스러운 비즈니스 영어로 쓴다.
				- 추가 요청: 회신 기한을 강조

				규칙:
				""").endsWith("형식:\nSubject: (one-line subject)\n\n(메일 본문)");
	}

	@Test
	@DisplayName("말투 여덟 가지, 받는 사람 다섯 가지, 분량 세 가지를 모두 안다")
	void system_선택지() {
		for (String tone : new String[] { "polite", "soft", "concise", "friendly", "firm", "apology", "thanks",
				"decline" }) {
			for (String audience : new String[] { "none", "boss", "peer", "customer", "partner" }) {
				for (String length : new String[] { "same", "shorter", "longer" }) {
					assertThat(MailPrompt.system(new MailRequest("원문", tone, audience, length, "ko", "")))
							.contains("- 말투: ");
				}
			}
		}
	}

	@Test
	@DisplayName("모르는 값을 고르면 거절한다")
	void system_모르는_값() {
		assertThatThrownBy(() -> MailPrompt.system(new MailRequest("원문", "angry", "none", "same", "ko", null)))
				.isInstanceOf(BadRequestException.class).hasMessage("말투을(를) 다시 골라 주세요.");
		assertThatThrownBy(() -> MailPrompt.system(new MailRequest("원문", "polite", null, "same", "ko", null)))
				.isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> MailPrompt.system(new MailRequest("원문", "polite", "none", "huge", "ko", null)))
				.isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> MailPrompt.system(new MailRequest("원문", "polite", "none", "same", "ja", null)))
				.isInstanceOf(BadRequestException.class).hasMessage("언어를 다시 골라 주세요.");
	}
}
