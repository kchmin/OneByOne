package io.github.kchmin.onebyone.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.List;

import org.hamcrest.Matchers;
import io.github.kchmin.onebyone.meeting.RecordingService;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.stt.SttEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SettingsController.class)
@Import({ SettingsStore.class, StatusService.class, SttEngine.class, EventHub.class })
class SettingsControllerTest {

	@TempDir
	static Path dir;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("onebyone.data-dir", () -> dir.resolve("data").toString());
		registry.add("onebyone.legacy-config", () -> dir.resolve("none.json").toString());
		registry.add("spring.datasource.url", () -> "jdbc:postgresql://db.local:5433/worklog");
		registry.add("spring.datasource.username", () -> "me");
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private SettingsStore store;

	@MockitoBean
	private JdbcTemplate jdbc;

	@MockitoBean
	private OllamaClient ollama;

	@MockitoBean
	private RecordingService recording;

	private static String body(String provider, String key, String language, String url) {
		return """
				{"ollama":{"url":"%s","model":""},
				 "ai":{"provider":"%s","claudeModel":"claude-opus-5-5","claudeKey":"%s"},
				 "stt":{"language":"%s"},
				 "recordingsDir":"C:/rec",
				 "after":{"tasks":true,"mail":false,"speakers":true}}
				""".formatted(url, provider, key, language);
	}

	@Test
	@DisplayName("설정을 돌려줄 때 DB 비밀번호는 없고, 저장된 API 키는 있는지만 알려 준다")
	void getConfig_hidesSecrets() throws Exception {
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("claude", "sk-ant-secret", "ko", "http://127.0.0.1:11434")))
				.andExpect(status().isOk());

		mvc.perform(get("/api/config"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.db.host").value("db.local"))
				.andExpect(jsonPath("$.db.port").value(5433))
				.andExpect(jsonPath("$.db.user").value("me"))
				.andExpect(jsonPath("$.db.database").value("worklog"))
				.andExpect(jsonPath("$.db.password").doesNotExist())
				.andExpect(jsonPath("$.ai.claudeKey").value(""))
				.andExpect(jsonPath("$.ai.hasClaudeKey").value(true))
				.andExpect(jsonPath("$.after.mail").value(false))
				.andExpect(content().string(Matchers.not(Matchers.containsString("sk-ant-secret"))));
	}

	@Test
	@DisplayName("API 키를 비워 보내면 저장된 키를 그대로 둔다")
	void setConfig_emptyKey_keepsStoredKey() throws Exception {
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("claude", "sk-first", "ko", "http://127.0.0.1:11434"))).andExpect(status().isOk());
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("claude", "", "en", "http://127.0.0.1:11434"))).andExpect(status().isOk());

		assertThat(store.get().ai().claudeKey()).isEqualTo("sk-first");
		assertThat(store.get().stt().language()).isEqualTo("en");
	}

	@Test
	@DisplayName("상태: Ollama를 쓰면 연결 여부와 모델 목록을, Claude를 쓰면 키가 있는지를 본다")
	void status_followsProvider() throws Exception {
		given(jdbc.queryForObject("select 1", Integer.class)).willReturn(1);
		given(ollama.listModels("http://127.0.0.1:11434")).willReturn(List.of("gemma3:4b", "qwen3:8b"));

		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("ollama", "", "ko", "http://127.0.0.1:11434")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.db.ok").value(true))
				.andExpect(jsonPath("$.stt.state").value("stopped"))
				.andExpect(jsonPath("$.llm.ok").value(true))
				.andExpect(jsonPath("$.llm.provider").value("ollama"))
				.andExpect(jsonPath("$.llm.models.length()").value(2));

		given(ollama.listModels("http://127.0.0.1:11434")).willThrow(new IllegalStateException("down"));
		mvc.perform(get("/api/status"))
				.andExpect(jsonPath("$.llm.ok").value(false))
				.andExpect(jsonPath("$.llm.error").value("Ollama에 연결되지 않았습니다."))
				.andExpect(jsonPath("$.llm.models.length()").value(0));
	}

	@Test
	@DisplayName("DB에 연결하지 못하면 상태에 알리되, 내부 오류 내용은 넣지 않는다")
	void status_dbDown_reportsWithoutDetails() throws Exception {
		given(jdbc.queryForObject("select 1", Integer.class)).willThrow(new IllegalStateException("password=pw failed"));

		mvc.perform(get("/api/status"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.db.ok").value(false))
				.andExpect(jsonPath("$.db.error").value("데이터베이스에 연결하지 못했습니다."))
				.andExpect(content().string(Matchers.not(Matchers.containsString("password"))));
	}

	@Test
	@DisplayName("잘못된 값은 공통 오류 형식으로 거절한다")
	void setConfig_invalid_isRejected() throws Exception {
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("gpt", "", "ko", "http://127.0.0.1:11434")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("bad_request"));
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("ollama", "", "xx", "http://127.0.0.1:11434")))
				.andExpect(status().isBadRequest());
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON)
				.content(body("ollama", "", "ko", "file:///etc/passwd")))
				.andExpect(status().isBadRequest());
		mvc.perform(put("/api/config").contentType(MediaType.APPLICATION_JSON).content("{\"ollama\":{}}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid"));
	}
}
