package io.github.kchmin.onebyone.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 이 PC의 Ollama로 글을 쓴다. 기존 앱의 llm.ts와 같은 요청을 보낸다. */
@Component
public class OllamaChat {

	private static final Pattern NOT_GENERAL = Pattern.compile("coder|embed|code", Pattern.CASE_INSENSITIVE);
	private static final Pattern THINK = Pattern.compile("<think>[\\s\\S]*?</think>");

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
	private final JsonMapper mapper = JsonMapper.builder().build();

	/** 설치된 모델 중 글쓰기에 쓸 모델을 고른다. 설정한 모델이 없으면 코드·임베딩용이 아닌 첫 모델. 없으면 빈 문자열 */
	public static String pickModel(String configured, List<String> models) {
		if (configured != null && !configured.isEmpty() && models.contains(configured)) {
			return configured;
		}
		return models.stream().filter(name -> !NOT_GENERAL.matcher(name).find()).findFirst()
				.orElse(models.isEmpty() ? "" : models.get(0));
	}

	public String chat(String url, String model, GenerateRequest request) {
		try {
			// 추론(thinking) 모델은 느리므로 끄고, 지원하지 않는 모델이면 옵션 없이 다시 요청한다.
			HttpResponse<InputStream> response = send(url, model, request, Boolean.FALSE);
			if (response.statusCode() == 400) {
				response.body().close();
				response = send(url, model, request, null);
			}
			try (InputStream body = response.body()) {
				if (response.statusCode() != 200) {
					String detail = new String(body.readNBytes(2000), StandardCharsets.UTF_8);
					throw new AiException("회의록 정리 모델 호출 실패 (HTTP " + response.statusCode() + ") "
							+ detail.substring(0, Math.min(200, detail.length())));
				}
				request.onCancel(() -> closeQuietly(body));
				return read(body, request);
			}
		} catch (IOException ex) {
			if (request.isCancelled()) {
				throw new AiCancelledException();
			}
			throw new AiException("Ollama와의 연결이 끊겼습니다. (" + ex.getMessage() + ")", ex);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AiCancelledException();
		}
	}

	private HttpResponse<InputStream> send(String url, String model, GenerateRequest request, Boolean think)
			throws IOException, InterruptedException {
		if (request.isCancelled()) {
			throw new AiCancelledException();
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", model);
		body.put("stream", true);
		if (think != null) {
			body.put("think", think);
		}
		body.put("keep_alive", "30m");
		body.put("options", Map.of("temperature", 0.2, "num_ctx", 8192));
		body.put("messages", List.of(Map.of("role", "system", "content", request.system()),
				Map.of("role", "user", "content", request.user())));
		HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(url.replaceAll("/+$", "") + "/api/chat"))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
		return http.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
	}

	/** 한 줄에 하나씩 오는 JSON에서 글 조각을 모은다. */
	private String read(InputStream body, GenerateRequest request) throws IOException {
		StringBuilder full = new StringBuilder();
		BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
		String line;
		while ((line = reader.readLine()) != null) {
			if (request.isCancelled()) {
				throw new AiCancelledException();
			}
			if (line.isBlank()) {
				continue;
			}
			JsonNode json = mapper.readTree(line);
			if (json.path("error").isString()) {
				throw new AiException(json.path("error").asString());
			}
			JsonNode piece = json.path("message").path("content");
			if (piece.isString() && !piece.asString().isEmpty()) {
				full.append(piece.asString());
				request.emit(full.toString());
			}
		}
		if (request.isCancelled()) {
			throw new AiCancelledException();
		}
		return THINK.matcher(full).replaceAll("").strip();
	}

	private static void closeQuietly(InputStream body) {
		try {
			body.close();
		} catch (IOException ex) {
			// 이미 닫혔으면 할 일이 없다.
		}
	}
}
