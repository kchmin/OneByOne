package io.github.kchmin.onebyone.mail;

import java.util.Map;

import io.github.kchmin.onebyone.common.BadRequestException;

/** 메일 다듬기의 지시문. 기존 앱의 mail.ts에서 옮겼다. */
final class MailPrompt {

	private static final Map<String, String> TONES = Map.of(
			"polite", "격식을 갖춘 정중한 말투. 공손한 높임말을 쓰고 요청은 부드럽게 표현한다.",
			"soft", "부드럽고 배려하는 말투. 상대가 부담을 느끼지 않게 완곡하게 쓴다.",
			"concise", "군더더기 없이 간결한 말투. 인사말은 한 줄로 줄이고 용건을 먼저 쓴다.",
			"friendly", "친근하고 편안한 말투. 예의는 지키되 딱딱한 표현은 피한다.",
			"firm", "단호하고 분명한 말투. 예의는 지키되 요구 사항과 기한을 돌려 말하지 않는다.",
			"apology", "진심으로 사과하는 말투. 무엇이 문제였는지 인정하고, 원문에 있는 조치나 계획을 분명히 전한다.",
			"thanks", "감사를 전하는 말투. 무엇이 고마운지 구체적으로 짚는다.",
			"decline", "정중하게 거절하는 말투. 거절 의사는 분명히 하되 상대의 제안을 존중한다.");

	private static final Map<String, String> AUDIENCES = Map.of(
			"none", "",
			"boss", "받는 사람은 직장 상사다.",
			"peer", "받는 사람은 같은 회사의 동료다.",
			"customer", "받는 사람은 고객이다.",
			"partner", "받는 사람은 거래처나 협력사 담당자다.");

	private static final Map<String, String> LENGTHS = Map.of(
			"same", "분량은 원문과 비슷하게 맞춘다.",
			"shorter", "원문보다 짧게 줄인다.",
			"longer", "인사와 맺음말을 갖춰 원문보다 조금 넉넉하게 쓴다. 단, 새로운 사실을 덧붙이지는 않는다.");

	private MailPrompt() {
	}

	/** 고른 조건에 맞는 지시문. 고른 값이 목록에 없으면 BadRequestException */
	static String system(MailRequest request) {
		String tone = pick(TONES, request.tone(), "말투");
		String audience = pick(AUDIENCES, request.audience(), "받는 사람");
		String length = pick(LENGTHS, request.length(), "분량");
		if (!"ko".equals(request.language()) && !"en".equals(request.language())) {
			throw new BadRequestException("언어를 다시 골라 주세요.");
		}
		boolean english = "en".equals(request.language());
		String note = request.note() == null ? "" : request.note().strip();
		return "당신은 업무 메일을 다듬는 담당자입니다. [원문]을 아래 조건에 맞는 메일로 다시 씁니다.\n\n"
				+ "조건:\n"
				+ "- 말투: " + tone + "\n"
				+ (audience.isEmpty() ? "" : "- " + audience + "\n")
				+ "- " + length + "\n"
				+ "- " + (english ? "결과는 자연스러운 비즈니스 영어로 쓴다." : "결과는 한국어로 쓴다.") + "\n"
				+ (note.isEmpty() ? "" : "- 추가 요청: " + note + "\n")
				+ "\n"
				+ "규칙:\n"
				+ "- 원문에 있는 사실(날짜, 시간, 숫자, 이름, 요청 사항)은 빠뜨리거나 바꾸지 않습니다.\n"
				+ "- 원문에 없는 사실, 약속, 사유를 지어내지 않습니다.\n"
				+ "- 받는 사람이나 보내는 사람의 이름이 원문에 없으면 이름을 만들어 넣지 않습니다.\n"
				+ "- 설명이나 머리말 없이 아래 형식의 결과만 출력합니다.\n\n"
				+ "형식:\n"
				+ (english ? "Subject: (one-line subject)" : "제목: (한 줄 제목)") + "\n\n"
				+ "(메일 본문)";
	}

	private static String pick(Map<String, String> options, String key, String label) {
		String value = key == null ? null : options.get(key);
		if (value == null) {
			throw new BadRequestException(label + "을(를) 다시 골라 주세요.");
		}
		return value;
	}
}
