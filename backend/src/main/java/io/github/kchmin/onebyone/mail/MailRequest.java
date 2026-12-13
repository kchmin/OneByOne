package io.github.kchmin.onebyone.mail;

/**
 * 메일 다듬기 요청. 기존 앱의 MailRequest와 같은 모양이다.
 *
 * @param text     원문
 * @param tone     말투: polite, soft, concise, friendly, firm, apology, thanks, decline
 * @param audience 받는 사람: none, boss, peer, customer, partner
 * @param length   분량: same, shorter, longer
 * @param language 결과의 언어: ko, en
 * @param note     추가로 반영할 요청 (선택)
 */
public record MailRequest(String text, String tone, String audience, String length, String language, String note) {
}
