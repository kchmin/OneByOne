package io.github.kchmin.onebyone.mail;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 메일 다듬기 API. 기존 앱의 rewriteMail, cancelMail을 대신한다. */
@RestController
public class MailController {

	private final MailRewriteService service;

	public MailController(MailRewriteService service) {
		this.service = service;
	}

	/**
	 * @param text      다듬은 글. 도중에 멈췄으면 null
	 * @param cancelled 도중에 멈췄는지 (다른 요청이 새로 시작해서 멈춘 것도 포함)
	 */
	public record RewriteResponse(String text, boolean cancelled) {
	}

	/**
	 * 메일 초안을 고른 말투로 다시 쓴다. 다 쓸 때까지 기다린다. 쓰는 중인 글은 mailProgress 이벤트로 온다.
	 * 모델을 부르지 못하면 이유를 400으로 알린다.
	 */
	@PostMapping("/api/mail/rewrite")
	public RewriteResponse rewrite(@RequestBody MailRequest request) {
		String text = service.rewrite(request);
		return new RewriteResponse(text, text == null);
	}

	/** 쓰고 있는 것을 멈춘다. */
	@PostMapping("/api/mail/cancel")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void cancel() {
		service.cancel();
	}
}
