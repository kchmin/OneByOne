package io.github.kchmin.onebyone.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.kchmin.onebyone.ai.AiCancelledException;
import io.github.kchmin.onebyone.ai.AiException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 메일 다듬기 API. 글쓰기 모델은 부르지 않고 정해 둔 글을 돌려준다. DB는 쓰지 않는다. */
@WebMvcTest(MailController.class)
@Import({ MailRewriteService.class, EventHub.class })
class MailRewriteApiTest {

	private static final String REQUEST = """
			{"text":"  내일 회의 3시로 바꿔주세요.  ","tone":"polite","audience":"boss","length":"same","language":"ko","note":""}""";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private AiService ai;

	@MockitoSpyBean
	private EventHub hub;

	private final JsonMapper mapper = JsonMapper.builder().build();

	private JsonNode send(String url, String body, int expected) throws Exception {
		String text = mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().is(expected)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		return text.isEmpty() ? null : mapper.readTree(text);
	}

	@Test
	@DisplayName("다듬기: 조건에 맞는 지시문과 원문을 모델에 주고, 쓴 글을 돌려준다 (코드 블록 표시는 벗긴다)")
	void rewrite() throws Exception {
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			request.onText().accept("제목: 회의 시간");
			return "```text\n제목: 회의 시간 변경 요청\n\n안녕하세요.\n```";
		});

		JsonNode response = send("/api/mail/rewrite", REQUEST, 200);

		assertThat(response.get("text").asString()).isEqualTo("제목: 회의 시간 변경 요청\n\n안녕하세요.");
		assertThat(response.get("cancelled").asBoolean()).isFalse();
		ArgumentCaptor<GenerateRequest> request = ArgumentCaptor.forClass(GenerateRequest.class);
		verify(ai).generate(request.capture());
		assertThat(request.getValue().system()).contains("- 말투: 격식을 갖춘 정중한 말투.").contains("- 받는 사람은 직장 상사다.");
		assertThat(request.getValue().user()).isEqualTo("[원문]\n내일 회의 3시로 바꿔주세요.");
		verify(hub).publish("mailProgress", Map.of("text", "제목: 회의 시간"));
	}

	@Test
	@DisplayName("원문이 비었거나 고른 값이 틀리면 모델을 부르지 않고 거절한다")
	void rewrite_거절() throws Exception {
		assertThat(send("/api/mail/rewrite", REQUEST.replace("  내일 회의 3시로 바꿔주세요.  ", "   "), 400).get("message")
				.asString()).isEqualTo("메일 내용을 입력하세요.");
		send("/api/mail/rewrite", REQUEST.replace("polite", "rude"), 400);
		send("/api/mail/rewrite", "{\"text\":\"원문\"}", 400);
		verify(ai, never()).generate(any());
	}

	@Test
	@DisplayName("모델을 부르지 못하면 이유를 그대로 알린다")
	void rewrite_모델_실패() throws Exception {
		when(ai.generate(any())).thenThrow(new AiException("Ollama에 연결할 수 없습니다."));

		JsonNode error = send("/api/mail/rewrite", REQUEST, 400);

		assertThat(error.get("code").asString()).isEqualTo("ai_failed");
		assertThat(error.get("message").asString()).isEqualTo("Ollama에 연결할 수 없습니다.");
	}

	@Test
	@DisplayName("멈추기: 쓰던 것을 멈추고, 기다리던 요청은 멈췄다고 답한다. 멈춘 뒤에는 쓰는 중인 글을 알리지 않는다")
	void cancel() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch cancelled = new CountDownLatch(1);
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			started.countDown();
			cancelled.await(5, TimeUnit.SECONDS);
			// 멈춘 뒤에 늦게 도착한 글
			request.onText().accept("늦게 온 글");
			if (request.cancel().isCancelled()) {
				throw new AiCancelledException();
			}
			return "끝까지 쓴 글";
		});

		CompletableFuture<JsonNode> waiting = CompletableFuture.supplyAsync(() -> {
			try {
				return send("/api/mail/rewrite", REQUEST, 200);
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		});
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
		send("/api/mail/cancel", "", 204);
		cancelled.countDown();

		JsonNode response = waiting.get(5, TimeUnit.SECONDS);
		assertThat(response.get("cancelled").asBoolean()).isTrue();
		assertThat(response.get("text").isNull()).isTrue();
		verify(hub, never()).publish(eq("mailProgress"), any());
		// 쓰고 있지 않을 때 멈추기는 아무 일도 없다.
		send("/api/mail/cancel", "", 204);
	}

	@Test
	@DisplayName("새로 다듬기를 시작하면 앞서 쓰던 것은 멈춘다")
	void rewrite_다시_시작() throws Exception {
		CountDownLatch firstStarted = new CountDownLatch(1);
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			if (request.user().contains("첫째")) {
				firstStarted.countDown();
				for (int i = 0; i < 100 && !request.cancel().isCancelled(); i++) {
					Thread.sleep(50);
				}
				throw new AiCancelledException();
			}
			return "둘째 결과";
		});

		CompletableFuture<JsonNode> first = CompletableFuture.supplyAsync(() -> {
			try {
				return send("/api/mail/rewrite", REQUEST.replace("내일 회의 3시로 바꿔주세요.", "첫째"), 200);
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		});
		assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();

		JsonNode second = send("/api/mail/rewrite", REQUEST.replace("내일 회의 3시로 바꿔주세요.", "둘째"), 200);

		assertThat(second.get("text").asString()).isEqualTo("둘째 결과");
		assertThat(first.get(5, TimeUnit.SECONDS).get("cancelled").asBoolean()).isTrue();
	}
}
