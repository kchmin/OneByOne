package io.github.kchmin.onebyone.ai;

import java.util.List;

import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.OllamaClient;
import io.github.kchmin.onebyone.settings.SettingsStore;

/** 설정에서 고른 모델(이 PC의 Ollama 또는 Claude)로 글을 쓴다. 회의록, 보고서, 메일, 문서 Q&A가 모두 이것을 쓴다. */
@Service
public class AiService {

	private final SettingsStore settings;
	private final OllamaClient ollama;
	private final OllamaChat ollamaChat;
	private final ClaudeChat claudeChat;

	public AiService(SettingsStore settings, OllamaClient ollama, OllamaChat ollamaChat, ClaudeChat claudeChat) {
		this.settings = settings;
		this.ollama = ollama;
		this.ollamaChat = ollamaChat;
		this.claudeChat = claudeChat;
	}

	/**
	 * 글을 쓴다. 다 쓸 때까지 기다렸다가 쓴 글을 돌려준다.
	 *
	 * @throws AiException          모델을 부르지 못했을 때 (메시지를 사용자에게 보여 준다)
	 * @throws AiCancelledException 도중에 멈췄을 때
	 */
	public String generate(GenerateRequest request) {
		AppSettings current = settings.get();
		if (AppSettings.PROVIDER_CLAUDE.equals(current.ai().provider())) {
			return claudeChat.chat(current.ai().claudeKey(), current.ai().claudeModel(), request);
		}
		String url = current.ollama().url();
		return ollamaChat.chat(url, localModel(current), request);
	}

	/** 설정 화면의 연결 확인용: 짧게 한 번 불러 본다. 60초 안에 답이 없으면 멈춘다. */
	public String test() {
		Cancel cancel = new Cancel();
		Thread timer = Thread.ofVirtual().start(() -> {
			try {
				Thread.sleep(60_000);
				cancel.cancel();
			} catch (InterruptedException ex) {
				// 제때 끝났다.
			}
		});
		try {
			String text = generate(new GenerateRequest("한 단어로만 답합니다.", "\"확인\"이라고만 답하세요.", null, cancel));
			return text.substring(0, Math.min(80, text.length()));
		} catch (AiCancelledException ex) {
			throw new AiException("모델이 60초 안에 답하지 않았습니다.");
		} finally {
			timer.interrupt();
		}
	}

	/** 글을 쓸 때 쓸 로컬 모델을 정한다. 연결할 수 없거나 모델이 없으면 이유를 알려 준다. */
	private String localModel(AppSettings current) {
		String url = current.ollama().url();
		List<String> models;
		try {
			models = ollama.listModels(url);
		} catch (Exception ex) {
			throw new AiException("Ollama에 연결할 수 없습니다 (" + url + "). Ollama가 실행 중인지 확인하세요.", ex);
		}
		String model = OllamaChat.pickModel(current.ollama().model(), models);
		if (model.isEmpty()) {
			throw new AiException("Ollama에 설치된 모델이 없습니다. 예: ollama pull qwen3:8b");
		}
		return model;
	}
}
