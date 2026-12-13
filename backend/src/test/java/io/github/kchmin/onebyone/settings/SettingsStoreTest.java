package io.github.kchmin.onebyone.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsStoreTest {

	@TempDir
	Path dir;

	private SettingsStore store(String legacy) {
		return new SettingsStore(dir.resolve("data").toString(), legacy);
	}

	private Path legacyFile(String json) throws Exception {
		Path file = dir.resolve("legacy.json");
		Files.writeString(file, json);
		return file;
	}

	@Test
	@DisplayName("저장된 설정도 기존 앱의 설정도 없으면 기존 앱과 같은 기본값을 쓴다")
	void get_withoutAnyFile_returnsDefaults() {
		AppSettings settings = store(dir.resolve("none.json").toString()).get();

		assertThat(settings.ollama().url()).isEqualTo("http://127.0.0.1:11434");
		assertThat(settings.ai().provider()).isEqualTo("ollama");
		assertThat(settings.stt().language()).isEqualTo("ko");
		assertThat(settings.after()).isEqualTo(new AppSettings.After(true, true, true));
		assertThat(settings.hasClaudeKey()).isFalse();
		assertThat(dir.resolve("data/config.json")).doesNotExist();
	}

	@Test
	@DisplayName("처음에는 기존 앱의 설정에서 해당하는 값을 가져오고, DB 비밀번호와 API 키는 가져오지 않는다")
	void get_firstRun_seedsFromLegacy() throws Exception {
		Path legacy = legacyFile("""
				{"db":{"host":"localhost","password":"db-secret"},
				 "ollama":{"url":"http://127.0.0.1:9999","model":"qwen3:8b"},
				 "ai":{"provider":"claude","claudeModel":"claude-sonnet-5-5","claudeKey":"enc:AAAA"},
				 "stt":{"language":"en"},
				 "recordingsDir":"D:\\\\rec",
				 "after":{"tasks":false},
				 "desk":{"enabled":true}}
				""");

		AppSettings settings = store(legacy.toString()).get();

		assertThat(settings.ollama()).isEqualTo(new AppSettings.Ollama("http://127.0.0.1:9999", "qwen3:8b"));
		assertThat(settings.ai().provider()).isEqualTo("claude");
		assertThat(settings.ai().claudeModel()).isEqualTo("claude-sonnet-5-5");
		assertThat(settings.hasClaudeKey()).isFalse();
		assertThat(settings.stt().language()).isEqualTo("en");
		assertThat(settings.recordingsDir()).isEqualTo("D:\\rec");
		assertThat(settings.after()).isEqualTo(new AppSettings.After(false, true, true));

		String saved = Files.readString(dir.resolve("data/config.json"));
		assertThat(saved).doesNotContain("db-secret").doesNotContain("enc:AAAA").doesNotContain("desk");
	}

	@Test
	@DisplayName("저장한 설정은 다시 읽어도 같고, 한 번 저장한 뒤에는 기존 앱의 설정을 다시 가져오지 않는다")
	void save_thenReload_keepsValues() throws Exception {
		Path legacy = legacyFile("{\"stt\":{\"language\":\"en\"}}");
		SettingsStore first = store(legacy.toString());
		AppSettings base = first.get();
		first.save(new AppSettings(base.ollama(), new AppSettings.Ai("claude", "claude-opus-5-5", "sk-test"),
				new AppSettings.Stt("ja"), base.recordingsDir(), new AppSettings.After(false, false, true)));
		Files.writeString(legacy, "{\"stt\":{\"language\":\"zh\"}}");

		AppSettings reloaded = store(legacy.toString()).get();

		assertThat(reloaded.stt().language()).isEqualTo("ja");
		assertThat(reloaded.ai().claudeKey()).isEqualTo("sk-test");
		assertThat(reloaded.after()).isEqualTo(new AppSettings.After(false, false, true));
	}

	@Test
	@DisplayName("저장된 파일에 없는 항목은 기본값으로 채우고, 깨진 파일이면 기본값을 쓴다")
	void get_partialOrBrokenFile_fallsBackToDefaults() throws Exception {
		Files.createDirectories(dir.resolve("data"));
		Files.writeString(dir.resolve("data/config.json"), "{\"stt\":{\"language\":\"en\"},\"unknown\":1}");
		assertThat(store("").get().stt().language()).isEqualTo("en");
		assertThat(store("").get().ollama().url()).isEqualTo("http://127.0.0.1:11434");

		Files.writeString(dir.resolve("data/config.json"), "{ broken");
		assertThat(store("").get().stt().language()).isEqualTo("ko");
	}

	@Test
	@DisplayName("기존 앱의 DB 접속 정보를 Spring 설정 값으로 바꾼다")
	void datasourceDefaults_readsLegacyDb() throws Exception {
		Path legacy = legacyFile("{\"db\":{\"host\":\"db.local\",\"port\":5433,\"user\":\"me\",\"password\":\"pw\",\"database\":\"worklog\"}}");

		assertThat(LegacyConfig.datasourceDefaults(legacy))
				.containsEntry("onebyone.legacy.db.url", "jdbc:postgresql://db.local:5433/worklog")
				.containsEntry("onebyone.legacy.db.user", "me")
				.containsEntry("onebyone.legacy.db.password", "pw");
		assertThat(LegacyConfig.datasourceDefaults(dir.resolve("none.json"))).isEmpty();
		assertThat(LegacyConfig.datasourceDefaults(null)).isEmpty();
	}
}
