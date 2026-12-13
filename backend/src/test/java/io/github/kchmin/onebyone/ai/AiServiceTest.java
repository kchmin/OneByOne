package io.github.kchmin.onebyone.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.OllamaClient;
import io.github.kchmin.onebyone.settings.SettingsStore;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 글쓰기 모델 계층을 가짜 Ollama·Claude 서버로 확인한다. 실제 모델은 부르지 않는다. */
class AiServiceTest {

	@TempDir
	Path dir;

	private final JsonMapper mapper = JsonMapper.builder().build();
	private HttpServer server;
	private String url;
	private SettingsStore settings;
	private AiService service;
	/** 가짜 서버가 받은 요청 본문 */
	private final List<JsonNode> received = new CopyOnWriteArrayList<>();
	private final List<String> apiKeys = new CopyOnWriteArrayList<>();

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newCachedThreadPool());
		server.start();
		url = "http://127.0.0.1:" + server.getAddress().getPort();
		settings = new SettingsStore(dir.resolve("data").toString(), dir.resolve("none.json").toString());
		service = new AiService(settings, new OllamaClient(), new OllamaChat(), new ClaudeChat(url));
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private void use(String provider, String ollamaModel) {
		AppSettings base = settings.get();
		settings.save(new AppSettings(new AppSettings.Ollama(url, ollamaModel),
				new AppSettings.Ai(provider, "claude-opus-5-5", "test-key"), base.stt(), base.recordingsDir(), base.after()));
	}

	private void ollamaModels(String... names) {
		StringBuilder json = new StringBuilder("{\"models\":[");
		for (int i = 0; i < names.length; i++) {
			json.append(i > 0 ? "," : "").append("{\"name\":\"").append(names[i]).append("\"}");
		}
		String body = json.append("]}").toString();
		server.createContext("/api/tags", exchange -> respond(exchange, 200, "application/json", body));
	}

	private JsonNode read(HttpExchange exchange) throws IOException {
		JsonNode body = mapper.readTree(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		received.add(body);
		return body;
	}

	private static void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", type);
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	/** Claude가 글을 보내는 형식(SSE) */
	private static String claudeEvents(String stopReason, String... pieces) {
		StringBuilder sse = new StringBuilder();
		sse.append(event("message_start",
				"{\"type\":\"message_start\",\"message\":{\"id\":\"msg_1\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-5\",\"content\":[],\"stop_reason\":null,\"stop_sequence\":null,\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}}"));
		sse.append(event("content_block_start",
				"{\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}"));
		for (String piece : pieces) {
			sse.append(event("content_block_delta",
					"{\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"" + piece + "\"}}"));
		}
		sse.append(event("content_block_stop", "{\"type\":\"content_block_stop\",\"index\":0}"));
		sse.append(event("message_delta", "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"" + stopReason
				+ "\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":5}}"));
		sse.append(event("message_stop", "{\"type\":\"message_stop\"}"));
		return sse.toString();
	}

	private static String event(String name, String data) {
		return "event: " + name + "\ndata: " + data + "\n\n";
	}

	private void claude(int status, String type, String body) {
		server.createContext("/v1/messages", exchange -> {
			// 지금 SDK는 API 키를 Authorization 헤더로 보낸다.
			apiKeys.add(exchange.getRequestHeaders().getFirst("Authorization"));
			read(exchange);
			respond(exchange, status, type, body);
		});
	}

	@Test
	@DisplayName("쓸 모델 고르기: 설정한 모델이 있으면 그것, 없으면 코드·임베딩용이 아닌 첫 모델")
	void pickModel_규칙() {
		assertThat(OllamaChat.pickModel("b", List.of("a", "b"))).isEqualTo("b");
		assertThat(OllamaChat.pickModel("없는모델", List.of("qwen-coder", "nomic-embed", "qwen3:8b"))).isEqualTo("qwen3:8b");
		assertThat(OllamaChat.pickModel("", List.of("qwen-coder"))).isEqualTo("qwen-coder");
		assertThat(OllamaChat.pickModel("", List.of())).isEmpty();
	}

	@Test
	@DisplayName("Ollama: 쓰는 중인 글을 차례로 받고, 다 쓴 글에서 생각 부분은 뺀다")
	void ollama_쓰는_중인_글() {
		use("ollama", "");
		ollamaModels("qwen-coder", "qwen3:8b");
		server.createContext("/api/chat", exchange -> {
			read(exchange);
			respond(exchange, 200, "application/x-ndjson",
					"{\"message\":{\"content\":\"<think>고민</think>\"}}\n{\"message\":{\"content\":\"안녕\"}}\n\n{\"message\":{\"content\":\"하세요 \"},\"done\":true}\n");
		});
		List<String> seen = new ArrayList<>();

		String text = service.generate(new GenerateRequest("지시", "쓸 거리", seen::add, null));

		assertThat(text).isEqualTo("안녕하세요");
		assertThat(seen).containsExactly("<think>고민</think>", "<think>고민</think>안녕", "<think>고민</think>안녕하세요 ");
		JsonNode sent = received.get(0);
		assertThat(sent.get("model").asString()).isEqualTo("qwen3:8b");
		assertThat(sent.get("think").booleanValue()).isFalse();
		assertThat(sent.get("stream").booleanValue()).isTrue();
		assertThat(sent.get("messages").get(0).get("content").asString()).isEqualTo("지시");
		assertThat(sent.get("messages").get(1).get("content").asString()).isEqualTo("쓸 거리");
		assertThat(sent.get("options").get("num_ctx").intValue()).isEqualTo(8192);
	}

	@Test
	@DisplayName("Ollama: 생각 끄기를 모르는 모델이면 그 옵션 없이 다시 부른다")
	void ollama_think_없이_다시() {
		use("ollama", "old-model");
		ollamaModels("old-model");
		server.createContext("/api/chat", exchange -> {
			JsonNode body = read(exchange);
			if (body.has("think")) {
				respond(exchange, 400, "application/json", "{\"error\":\"does not support thinking\"}");
			} else {
				respond(exchange, 200, "application/x-ndjson", "{\"message\":{\"content\":\"확인\"}}\n");
			}
		});

		assertThat(service.test()).isEqualTo("확인");
		assertThat(received).hasSize(2);
		assertThat(received.get(1).has("think")).isFalse();
	}

	@Test
	@DisplayName("Ollama: 연결할 수 없거나 모델이 없거나 오류를 보내면 이유를 알린다")
	void ollama_오류() {
		use("ollama", "");
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessageContaining("Ollama에 연결할 수 없습니다").hasMessageContaining(url);

		ollamaModels();
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessageContaining("설치된 모델이 없습니다");

		server.removeContext("/api/tags");
		ollamaModels("m");
		server.createContext("/api/chat", exchange -> {
			read(exchange);
			respond(exchange, 200, "application/x-ndjson", "{\"error\":\"model failed to load\"}\n");
		});
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessage("model failed to load");

		server.removeContext("/api/chat");
		server.createContext("/api/chat", exchange -> {
			read(exchange);
			respond(exchange, 500, "text/plain", "서버 고장");
		});
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessageContaining("HTTP 500").hasMessageContaining("서버 고장");
	}

	@Test
	@DisplayName("Ollama: 도중에 멈추면 연결을 끊고 멈췄다고 알린다")
	void ollama_멈추기() throws Exception {
		use("ollama", "");
		ollamaModels("m");
		CountDownLatch release = new CountDownLatch(1);
		server.createContext("/api/chat", exchange -> {
			read(exchange);
			exchange.getResponseHeaders().set("Content-Type", "application/x-ndjson");
			exchange.sendResponseHeaders(200, 0);
			OutputStream out = exchange.getResponseBody();
			out.write("{\"message\":{\"content\":\"쓰는 중\"}}\n".getBytes(StandardCharsets.UTF_8));
			out.flush();
			try {
				// 멈출 때까지 다음 글을 보내지 않는다.
				release.await(10, TimeUnit.SECONDS);
				out.close();
			} catch (Exception ex) {
				// 상대가 연결을 끊었다.
			}
		});
		Cancel cancel = new Cancel();
		List<String> seen = new CopyOnWriteArrayList<>();

		long started = System.nanoTime();
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u", full -> {
			seen.add(full);
			Thread.ofVirtual().start(cancel::cancel);
		}, cancel))).isInstanceOf(AiCancelledException.class);
		release.countDown();

		assertThat(seen).containsExactly("쓰는 중");
		assertThat(elapsedMs(started)).isLessThan(5000);
		// 시작하기 전에 이미 멈춘 요청은 모델을 부르지 않는다.
		int before = received.size();
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u", null, cancel)))
				.isInstanceOf(AiCancelledException.class);
		assertThat(received).hasSize(before);
	}

	private static long elapsedMs(long startedNanos) {
		return (System.nanoTime() - startedNanos) / 1_000_000;
	}

	@Test
	@DisplayName("Claude: 설정한 모델과 키로 부르고, 쓰는 중인 글을 차례로 받는다")
	void claude_쓰는_중인_글() {
		use("claude", "");
		claude(200, "text/event-stream", claudeEvents("end_turn", "회의록 ", "초안\\n", "입니다 "));
		List<String> seen = new ArrayList<>();

		String text = service.generate(new GenerateRequest("지시", "쓸 거리", seen::add, null));

		assertThat(text).isEqualTo("회의록 초안\n입니다");
		assertThat(seen).containsExactly("회의록 ", "회의록 초안\n", "회의록 초안\n입니다 ");
		assertThat(apiKeys).containsExactly("Bearer test-key");
		JsonNode sent = received.get(0);
		assertThat(sent.get("model").asString()).isEqualTo("claude-opus-5-5");
		assertThat(sent.get("stream").booleanValue()).isTrue();
		assertThat(sent.get("max_tokens").intValue()).isEqualTo(64000);
		assertThat(sent.get("system").asString()).isEqualTo("지시");
		assertThat(sent.get("messages").get(0).get("role").asString()).isEqualTo("user");
		// 지금 모델은 temperature 같은 값을 받지 않는다.
		assertThat(sent.has("temperature")).isFalse();
	}

	@Test
	@DisplayName("Claude: 키가 없거나 틀리거나 한도에 걸리면 이유를 알린다")
	void claude_오류() {
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), new AppSettings.Ai("claude", "claude-opus-5-5", ""), base.stt(),
				base.recordingsDir(), base.after()));
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessage("Claude API 키가 없습니다. 설정에서 키를 입력하세요.");
		assertThat(received).isEmpty();

		use("claude", "");
		claude(401, "application/json",
				"{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}");
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessage("Claude API 키가 올바르지 않습니다. 설정에서 키를 확인하세요.");

		server.removeContext("/v1/messages");
		claude(400, "application/json",
				"{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"model: unknown\"}}");
		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessageContaining("Claude 호출 실패 (HTTP 400)").hasMessageContaining("model: unknown");
	}

	@Test
	@DisplayName("Claude: 답하지 않겠다고 하면(refusal) 빈 글 대신 이유를 알린다")
	void claude_거절() {
		use("claude", "");
		claude(200, "text/event-stream", claudeEvents("refusal"));

		assertThatThrownBy(() -> service.generate(new GenerateRequest("s", "u"))).isInstanceOf(AiException.class)
				.hasMessageContaining("답하지 않았습니다");
	}

	@Test
	@DisplayName("Claude: 도중에 멈추면 멈췄다고 알린다")
	void claude_멈추기() {
		use("claude", "");
		CountDownLatch release = new CountDownLatch(1);
		server.createContext("/v1/messages", exchange -> {
			read(exchange);
			exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
			exchange.sendResponseHeaders(200, 0);
			OutputStream out = exchange.getResponseBody();
			String all = claudeEvents("end_turn", "쓰는 중");
			out.write(all.substring(0, all.indexOf("event: content_block_stop")).getBytes(StandardCharsets.UTF_8));
			out.flush();
			try {
				release.await(10, TimeUnit.SECONDS);
				out.close();
			} catch (Exception ex) {
				// 상대가 연결을 끊었다.
			}
		});
		Cancel cancel = new Cancel();

		long started = System.nanoTime();
		assertThatThrownBy(() -> service.generate(
				new GenerateRequest("s", "u", full -> Thread.ofVirtual().start(cancel::cancel), cancel)))
				.isInstanceOf(AiCancelledException.class);
		release.countDown();
		assertThat(elapsedMs(started)).isLessThan(5000);
	}
}
