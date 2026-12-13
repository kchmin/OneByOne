package io.github.kchmin.onebyone.meeting;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttException;
import io.github.kchmin.onebyone.stt.SttStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.github.kchmin.onebyone.TestDatabase;
import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 녹음 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class RecordingApiTest {

	private static final String URL = "/api/meetings";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@TempDir
	Path dir;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private SettingsStore settings;

	@Autowired
	private RecordingService recording;

	/** 실제 엔진 대신 정해 둔 글을 돌려준다. */
	@MockitoBean
	private SttEngine stt;

	/** 회의록은 쓰지 않는다. 녹음이 시작하고 끝날 때 불렀는지만 본다. */
	@MockitoBean
	private MinutesService minutes;

	@MockitoBean
	private FollowupService followup;

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final List<Integer> created = new ArrayList<>();

	@BeforeEach
	void setUp() {
		when(stt.status()).thenReturn(new SttStatus(SttStatus.STOPPED, null));
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), dir.resolve("녹음").toString(), base.after()));
	}

	/** 말 조각을 받아 적는 일은 다른 연결에서 하므로 @Transactional로 되돌릴 수 없다. 만든 회의를 직접 지운다. */
	@AfterEach
	void cleanUp() {
		recording.closeAbandoned(Long.MAX_VALUE);
		for (Integer id : created) {
			jdbc.update("delete from meetings where id = ?", id);
		}
	}

	private JsonNode send(MockHttpServletRequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private int meeting(String title) throws Exception {
		int id = send(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"" + title + "\"}"), 201)
				.get("id").intValue();
		created.add(id);
		return id;
	}

	private MockHttpServletRequestBuilder bytes(String path, byte[] body) {
		return post(path).contentType(MediaType.APPLICATION_OCTET_STREAM).content(body);
	}

	private Map<String, Object> row(int id) {
		return jdbc.queryForMap("select status, audio_path, audio_duration_ms, ended_at from meetings where id = ?", id);
	}

	@Test
	@DisplayName("녹음: 소리 조각은 파일에 이어 쓰고, 말 조각은 받아 적어 문장으로 남기고, 끝내면 길이와 종료 시각이 적힌다")
	void record_처음부터_끝까지() throws Exception {
		int id = meeting("녹음할 회의");
		when(stt.transcribe(any(), eq("ko"))).thenReturn("첫 문장입니다", "", "셋째 문장입니다");

		send(post(URL + "/" + id + "/recording/start"), 204);

		Map<String, Object> during = row(id);
		assertThat(during.get("status")).isEqualTo("recording");
		Path file = Path.of((String) during.get("audio_path"));
		assertThat(file.getParent()).isEqualTo(dir.resolve("녹음"));
		assertThat(file.getFileName().toString()).startsWith("onebyone-meeting-" + id + "-").endsWith(".webm");
		assertThat(during.get("ended_at")).isNull();
		verify(stt, timeout(2000)).start("ko");
		// 녹음하는 동안 회의록을 주기적으로 고쳐 쓴다.
		verify(minutes).startLive(id);
		verify(minutes, never()).finish(id);

		send(bytes(URL + "/" + id + "/recording/audio", new byte[] { 1, 2, 3 }), 204);
		send(post(URL + "/" + id + "/recording/audio"), 204);
		send(bytes(URL + "/" + id + "/recording/audio", new byte[] { 4, 5 }), 204);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=1000&endMs=2500", new byte[3200]), 202);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=3000&endMs=4000", new byte[3200]), 202);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=5000&endMs=7000", new byte[3200]), 202);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=5000&endMs=4000", new byte[3200]), 400);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=0&endMs=10", new byte[3]), 400);

		JsonNode done = send(post(URL + "/" + id + "/recording/stop?durationMs=7300"), 200);

		assertThat(done.get("status").asString()).isEqualTo("done");
		assertThat(done.get("hasAudio").booleanValue()).isTrue();
		assertThat(done.get("audioDurationMs").intValue()).isEqualTo(7300);
		assertThat(done.get("endedAt").isNull()).isFalse();
		// 받아 적은 글이 비어 있던 둘째 조각은 문장으로 남지 않는다.
		assertThat(done.get("segments").valueStream().map(s -> s.get("text").asString()).toList())
				.containsExactly("첫 문장입니다", "셋째 문장입니다");
		assertThat(done.get("segments").get(1).get("startMs").intValue()).isEqualTo(5000);
		assertThat(done.get("segments").get(1).get("endMs").intValue()).isEqualTo(7000);
		assertThat(done.get("segments").get(1).get("speaker").isNull()).isTrue();
		assertThat(Files.readAllBytes(file)).containsExactly(1, 2, 3, 4, 5);
		// 녹음이 끝나면 남은 발언까지 회의록에 반영하고, 그 뒤에 할 일 등록 등을 한다.
		org.mockito.InOrder order = org.mockito.Mockito.inOrder(minutes, followup);
		order.verify(minutes, timeout(2000)).finish(id);
		order.verify(followup, timeout(2000)).afterMeeting(id);
		assertThat(jdbc.queryForObject("select count(*) from transcript_segments where meeting_id = ?", Integer.class, id))
				.isEqualTo(2);
		assertThat(row(id).get("status")).isEqualTo("done");
	}

	@Test
	@DisplayName("끝낼 때 녹음 파일 전체를 보내면 그것으로 바꿔 쓴다")
	void stop_최종_파일() throws Exception {
		int id = meeting("최종 파일");
		send(post(URL + "/" + id + "/recording/start"), 204);
		send(bytes(URL + "/" + id + "/recording/audio", new byte[] { 1, 2, 3 }), 204);

		send(bytes(URL + "/" + id + "/recording/stop?durationMs=1000", new byte[] { 9, 8, 7, 6 }), 200);

		assertThat(Files.readAllBytes(Path.of((String) row(id).get("audio_path")))).containsExactly(9, 8, 7, 6);
		// 녹음 파일을 들을 수 있다.
		assertThat(mvc.perform(get(URL + "/" + id + "/audio")).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsByteArray()).containsExactly(9, 8, 7, 6);
	}

	@Test
	@DisplayName("한 번에 한 회의만 녹음하고, 이미 녹음한 회의는 다시 녹음할 수 없다")
	void start_제한() throws Exception {
		int first = meeting("첫 회의");
		int second = meeting("둘째 회의");
		send(post(URL + "/" + first + "/recording/start"), 204);

		assertThat(send(post(URL + "/" + second + "/recording/start"), 400).get("message").asString())
				.isEqualTo("이미 다른 회의를 녹음하고 있습니다.");
		assertThat(send(post(URL + "/" + second + "/recording/stop?durationMs=1"), 400).get("message").asString())
				.isEqualTo("녹음 중인 회의가 아닙니다.");
		// 녹음 중이 아닌 회의로 온 조각은 버린다.
		send(bytes(URL + "/" + second + "/recording/audio", new byte[] { 1 }), 204);
		send(bytes(URL + "/" + second + "/recording/speech?startMs=0&endMs=10", new byte[320]), 202);
		assertThat(row(second).get("audio_path")).isNull();

		send(post(URL + "/" + first + "/recording/stop?durationMs=10"), 200);
		assertThat(send(post(URL + "/" + first + "/recording/start"), 400).get("message").asString())
				.isEqualTo("이미 녹음된 회의입니다. 새 회의를 만들어 녹음하세요.");
		send(post(URL + "/-1/recording/start"), 404);
		verify(stt, never()).transcribe(any(), any());
	}

	@Test
	@DisplayName("녹음 중에는 그 회의를 지울 수 없고 설정도 바꿀 수 없다")
	void recording_중_제한() throws Exception {
		int id = meeting("녹음 중인 회의");
		send(post(URL + "/" + id + "/recording/start"), 204);

		assertThat(send(delete(URL + "/" + id), 400).get("message").asString()).isEqualTo("녹음 중인 회의는 삭제할 수 없습니다.");
		String config = mvc.perform(get("/api/config")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(send(put("/api/config").contentType(MediaType.APPLICATION_JSON).content(config), 400).get("message")
				.asString()).isEqualTo("녹음 중에는 설정을 바꿀 수 없습니다.");

		send(post(URL + "/" + id + "/recording/stop?durationMs=10"), 200);
		send(put("/api/config").contentType(MediaType.APPLICATION_JSON).content(config), 200);
	}

	@Test
	@DisplayName("음성 인식이 실패해도 녹음은 끝까지 되고, 그 조각만 문장으로 남지 않는다")
	void speech_인식_실패() throws Exception {
		int id = meeting("인식 실패");
		when(stt.transcribe(any(), any())).thenThrow(new SttException("음성 인식 실패 (HTTP 500)")).thenReturn("다음 문장");
		send(post(URL + "/" + id + "/recording/start"), 204);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=0&endMs=1000", new byte[3200]), 202);
		send(bytes(URL + "/" + id + "/recording/speech?startMs=2000&endMs=3000", new byte[3200]), 202);

		JsonNode done = send(post(URL + "/" + id + "/recording/stop?durationMs=3000"), 200);

		assertThat(done.get("segments").valueStream().map(s -> s.get("text").asString()).toList()).containsExactly("다음 문장");
	}

	@Test
	@DisplayName("브라우저가 사라진 녹음은 서버가 마무리한다 (길이는 알 수 없다)")
	void closeAbandoned_마무리() throws Exception {
		int id = meeting("탭을 닫은 회의");
		send(post(URL + "/" + id + "/recording/start"), 204);
		send(bytes(URL + "/" + id + "/recording/audio", new byte[] { 1 }), 204);
		long now = System.currentTimeMillis();

		assertThat(recording.closeAbandoned(now + RecordingService.ABANDONED_MS - 5_000)).isFalse();
		assertThat(row(id).get("status")).isEqualTo("recording");

		assertThat(recording.closeAbandoned(now + RecordingService.ABANDONED_MS + 5_000)).isTrue();
		verify(minutes, timeout(2000)).finish(id);
		Map<String, Object> after = row(id);
		assertThat(after.get("status")).isEqualTo("done");
		assertThat(after.get("audio_duration_ms")).isNull();
		assertThat(after.get("ended_at")).isNotNull();
		assertThat(recording.recordingMeetingId()).isEmpty();
		// 다른 회의를 다시 녹음할 수 있다.
		int next = meeting("다음 회의");
		send(post(URL + "/" + next + "/recording/start"), 204);
		send(post(URL + "/" + next + "/recording/stop?durationMs=5"), 200);
	}

	@Test
	@DisplayName("회의를 지우면 웹에서 녹음한 파일은 지우고, 기존 앱이 저장한 녹음 파일은 그대로 둔다")
	void delete_녹음_파일() throws Exception {
		int web = meeting("웹에서 녹음");
		send(post(URL + "/" + web + "/recording/start"), 204);
		send(post(URL + "/" + web + "/recording/stop?durationMs=5"), 200);
		Path webFile = Path.of((String) row(web).get("audio_path"));
		int legacy = meeting("기존 앱에서 녹음");
		Path legacyFile = Files.write(dir.resolve("meeting-" + legacy + "-20260101-100000.webm"), new byte[] { 1 });
		jdbc.update("update meetings set audio_path = ?, status = 'done' where id = ?", legacyFile.toString(), legacy);
		assertThat(webFile).exists();

		send(delete(URL + "/" + web), 204);
		send(delete(URL + "/" + legacy), 204);

		assertThat(webFile).doesNotExist();
		assertThat(legacyFile).exists();
	}
}
