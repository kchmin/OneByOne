package io.github.kchmin.onebyone.ai;

import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.SseException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;

/** Claude(Anthropic API)로 글을 쓴다. 공식 Java SDK를 쓴다. */
@Component
public class ClaudeChat {

	/** 한 번에 쓸 수 있는 글의 길이. 생각하는 데 쓰는 양도 여기에 들어가므로 넉넉히 준다. */
	private static final long MAX_TOKENS = 64_000L;

	private final String baseUrl;

	/** @param baseUrl 테스트에서 가짜 서버로 돌리기 위한 주소. 비어 있으면 Anthropic의 주소 */
	public ClaudeChat(@Value("${onebyone.claude.url:}") String baseUrl) {
		this.baseUrl = baseUrl;
	}

	public String chat(String apiKey, String model, GenerateRequest request) {
		if (apiKey == null || apiKey.isEmpty()) {
			throw new AiException("Claude API 키가 없습니다. 설정에서 키를 입력하세요.");
		}
		if (request.isCancelled()) {
			throw new AiCancelledException();
		}
		AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder().apiKey(apiKey);
		if (!baseUrl.isEmpty()) {
			builder.baseUrl(baseUrl);
		}
		AnthropicClient client = builder.build();
		MessageCreateParams params = MessageCreateParams.builder().model(model).maxTokens(MAX_TOKENS)
				.system(request.system()).addUserMessage(request.user()).build();
		StringBuilder full = new StringBuilder();
		AtomicBoolean refused = new AtomicBoolean();
		try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params)) {
			request.onCancel(stream::close);
			stream.stream().forEach(event -> {
				event.contentBlockDelta().flatMap(delta -> delta.delta().text()).ifPresent(text -> {
					full.append(text.text());
					request.emit(full.toString());
				});
				event.messageDelta().flatMap(delta -> delta.delta().stopReason())
						.filter(StopReason.REFUSAL::equals).ifPresent(reason -> refused.set(true));
			});
		} catch (UnauthorizedException ex) {
			throw new AiException("Claude API 키가 올바르지 않습니다. 설정에서 키를 확인하세요.", ex);
		} catch (RateLimitException ex) {
			throw new AiException("Claude 사용 한도에 걸렸습니다. 잠시 뒤 다시 시도하세요. " + detail(ex), ex);
		} catch (SseException ex) {
			// 글을 쓰는 도중에 서버가 알린 오류
			throw cancelledOr(request, new AiException("Claude 오류: " + detail(ex), ex));
		} catch (AnthropicServiceException ex) {
			throw new AiException("Claude 호출 실패 (HTTP " + ex.statusCode() + ") " + detail(ex), ex);
		} catch (AnthropicIoException ex) {
			throw cancelledOr(request,
					new AiException("Claude에 연결할 수 없습니다. 인터넷 연결을 확인하세요. (" + ex.getMessage() + ")", ex));
		} catch (RuntimeException ex) {
			if (ex instanceof AiException || ex instanceof AiCancelledException) {
				throw ex;
			}
			throw cancelledOr(request, new AiException("Claude 호출 실패: " + ex.getMessage(), ex));
		} finally {
			client.close();
		}
		if (request.isCancelled()) {
			throw new AiCancelledException();
		}
		if (refused.get() && full.isEmpty()) {
			throw new AiException("Claude가 이 요청에 답하지 않았습니다. 내용을 바꾸거나 다른 모델을 골라 다시 시도하세요.");
		}
		return full.toString().strip();
	}

	/** 멈추느라 연결을 끊어서 난 오류는 오류로 알리지 않는다. */
	private static RuntimeException cancelledOr(GenerateRequest request, AiException error) {
		return request.isCancelled() ? new AiCancelledException() : error;
	}

	private static String detail(Exception ex) {
		String message = ex.getMessage();
		return message == null ? "" : message.substring(0, Math.min(300, message.length()));
	}
}
