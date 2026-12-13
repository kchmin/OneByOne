package io.github.kchmin.onebyone.ai;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 글쓰기 모델 API. 기존 앱의 testAi를 대신한다. */
@RestController
public class AiController {

	private final AiService service;

	public AiController(AiService service) {
		this.service = service;
	}

	/** @param text 모델의 답 (앞 80자) */
	public record TestResponse(String text) {
	}

	/** 지금 설정으로 모델을 짧게 한 번 불러 본다. 부르지 못하면 이유를 400으로 알린다. */
	@PostMapping("/api/ai/test")
	public TestResponse test() {
		return new TestResponse(service.test());
	}
}
