package io.github.kchmin.onebyone.settings;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 이 PC의 Ollama에 물어본다. 설치된 모델 목록을 가져온다. 글쓰기는 ai 패키지의 OllamaChat이 한다. */
@Component
public class OllamaClient {

	private static final Duration TIMEOUT = Duration.ofSeconds(4);

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
	private final JsonMapper mapper = JsonMapper.builder().build();

	/** 설치된 모델 이름을 가나다순으로 돌려준다. 연결할 수 없으면 예외를 던진다. */
	public List<String> listModels(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url.replaceAll("/+$", "") + "/api/tags"))
				.timeout(TIMEOUT).GET().build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new IllegalStateException("Ollama 응답 오류 (HTTP " + response.statusCode() + ")");
		}
		List<String> names = new ArrayList<>();
		for (JsonNode model : mapper.readTree(response.body()).path("models")) {
			if (model.path("name").isString()) {
				names.add(model.path("name").asString());
			}
		}
		Collections.sort(names);
		return names;
	}
}
