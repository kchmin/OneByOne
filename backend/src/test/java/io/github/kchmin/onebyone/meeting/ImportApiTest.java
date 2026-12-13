package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.github.kchmin.onebyone.TestDatabase;
import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 녹음 파일 가져오기를 테스트용 DB에서 확인한다. 음성 인식 엔진은 가짜를 쓴다.
 * 변환 도구(ffmpeg)가 필요한 테스트는 ONEBYONE_ENGINE_DIR에 ffmpeg가 있을 때만 돈다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class ImportApiTest {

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

	@Value("${onebyone.engine-dir}")
	private String engineDir;

	@Value("${onebyone.data-dir}")
	private String dataDir;

	@MockitoBean
	private SttEngine stt;

	/** 회의록은 쓰지 않는다. 받아 적은 뒤에 불렀는지만 본다. */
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

	/** 처리는 다른 연결에서 하므로 @Transactional로 되돌릴 수 없다. 만든 회의를 직접 지운다. */
	@AfterEach
	void cleanUp() throws Exception {
		for (Integer id : created) {
			waitUntilIdle(id);
			jdbc.update("delete from meetings where id = ?", id);
		}
	}

	private JsonNode send(MockHttpServletRequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private int upload(String name, Long lastModified, byte[] body) throws Exception {
		MockHttpServletRequestBuilder request = post(URL + "/import").param("name", name)
				.contentType(MediaType.APPLICATION_OCTET_STREAM).content(body);
		if (lastModified != null) {
			request.param("lastModified", String.valueOf(lastModified));
		}
		int id = send(request, 201).get("id").intValue();
		created.add(id);
		return id;
	}

	private String waitUntilIdle(int id) throws Exception {
		for (int i = 0; i < 300; i++) {
			JsonNode state = send(get(URL + "/" + id + "/import"), 200);
			if (state == null) {
				return null;
			}
			String phase = state.get("phase").asString();
			if (phase.equals("done") || phase.equals("error")) {
				return phase;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("처리가 끝나지 않았다");
	}

	private boolean hasFfmpeg() {
		return Files.isRegularFile(Path.of(engineDir, "ffmpeg", "ffmpeg.exe"));
	}

	/** 16kHz 한 채널 wav. 1초 무음, 2초 소리, 1.5초 무음, 2초 소리, 1.5초 무음 (모두 8초) */
	private static byte[] wav() {
		double[][] parts = { { 1, 0 }, { 2, 0.3 }, { 1.5, 0 }, { 2, 0.3 }, { 1.5, 0 } };
		ByteArrayOutputStream pcm = new ByteArrayOutputStream();
		for (double[] part : parts) {
			int count = (int) (part[0] * 16000);
			for (int i = 0; i < count; i++) {
				// 크기가 조금씩 달라지는 소리 (음량을 고르게 하는 필터를 거쳐도 말로 잡히게)
				int value = (int) (part[1] * 32767 * Math.sin(2 * Math.PI * 220 * i / 16000.0));
				pcm.write(value & 0xff);
				pcm.write((value >> 8) & 0xff);
			}
		}
		byte[] data = pcm.toByteArray();
		ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
		header.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + data.length)
				.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
				.putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16)
				.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data.length);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.writeBytes(header.array());
		out.writeBytes(data);
		return out.toByteArray();
	}

	@Test
	@DisplayName("파일 이름에서 확장자를 뺀 것이 회의 제목이 된다")
	void title() {
		assertThat(ImportService.title("주간 회의 12.13.m4a")).isEqualTo("주간 회의 12.13");
		assertThat(ImportService.title("C:\\녹음\\고객 미팅.mp3")).isEqualTo("고객 미팅");
		assertThat(ImportService.title("확장자없음")).isEqualTo("확장자없음");
		assertThat(ImportService.title(".mp3")).isEqualTo(".mp3");
		assertThat(ImportService.title("  ")).isEqualTo("가져온 녹음");
	}

	@Test
	@DisplayName("가져오기: 회의를 만들고, 재생용 파일로 바꾸고, 받아 적고, 녹음 길이로 시작 시각을 맞춘다")
	void import_처음부터_끝까지() throws Exception {
		assumeTrue(hasFfmpeg(), "ffmpeg가 없어 건너뛴다");
		when(stt.transcribe(any(), eq("ko"))).thenReturn("첫 문장입니다", "둘째 문장입니다");
		long modified = Instant.parse("2026-11-02T06:30:00Z").toEpochMilli();

		int id = upload("주간 회의.wav", modified, wav());

		assertThat(waitUntilIdle(id)).isEqualTo("done");
		verify(stt).start("ko");
		// 받아 적기가 끝나면 회의록을 쓰고, 그 뒤에 할 일 등록 등을 한다.
		org.mockito.InOrder order = org.mockito.Mockito.inOrder(minutes, followup);
		order.verify(minutes).finish(id);
		order.verify(followup, org.mockito.Mockito.timeout(2000)).afterMeeting(id);
		Map<String, Object> row = jdbc.queryForMap(
				"select title, status, audio_path, audio_duration_ms, started_at, ended_at from meetings where id = ?", id);
		assertThat(row.get("title")).isEqualTo("주간 회의");
		assertThat(row.get("status")).isEqualTo("done");
		assertThat((Integer) row.get("audio_duration_ms")).isBetween(7900, 8100);
		// 파일의 수정 시각이 녹음이 끝난 시각이고, 시작 시각은 거기서 녹음 길이만큼 앞이다.
		assertThat(((Timestamp) row.get("ended_at")).toInstant()).isEqualTo(Instant.ofEpochMilli(modified));
		assertThat(((Timestamp) row.get("started_at")).toInstant())
				.isEqualTo(Instant.ofEpochMilli(modified - (Integer) row.get("audio_duration_ms")));
		// 재생용 파일은 녹음 폴더에, 웹에서 만든 파일의 이름으로
		Path audio = Path.of((String) row.get("audio_path"));
		assertThat(audio.getParent()).isEqualTo(dir.resolve("녹음"));
		assertThat(audio.getFileName().toString()).startsWith("onebyone-meeting-" + id + "-").endsWith(".webm");
		assertThat(Files.size(audio)).isGreaterThan(1000);
		byte[] head = Files.readAllBytes(audio);
		assertThat(new byte[] { head[0], head[1], head[2], head[3] })
				.isEqualTo(new byte[] { 0x1a, 0x45, (byte) 0xdf, (byte) 0xa3 });

		JsonNode meeting = send(get(URL + "/" + id), 200);
		assertThat(meeting.get("hasAudio").asBoolean()).isTrue();
		assertThat(meeting.get("segments").valueStream().map(segment -> segment.get("text").asString()))
				.containsExactly("첫 문장입니다", "둘째 문장입니다");
		// 발언 시각은 파일 안의 위치다: 1초 근처와 4.5초 근처
		assertThat(meeting.get("segments").get(0).get("startMs").intValue()).isBetween(600, 1100);
		assertThat(meeting.get("segments").get(1).get("startMs").intValue()).isBetween(4100, 4600);
		// 변환한 파일을 그대로 들려준다.
		assertThat(mvc.perform(get(URL + "/" + id + "/audio")).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsByteArray()).isEqualTo(head);

		// 올린 원본은 남기지 않는다.
		try (Stream<Path> left = Files.list(Path.of(dataDir, "imports"))) {
			assertThat(left).isEmpty();
		}
		// 회의를 지우면 재생용 파일도 지운다.
		send(delete(URL + "/" + id), 204);
		assertThat(audio).doesNotExist();
	}

	@Test
	@DisplayName("소리가 없는 파일이면 오류 상태가 되고 회의는 남는다")
	void import_소리가_아닌_파일() throws Exception {
		assumeTrue(hasFfmpeg(), "ffmpeg가 없어 건너뛴다");

		int id = upload("메모.txt", null, "소리가 아닌 글".getBytes(StandardCharsets.UTF_8));

		assertThat(waitUntilIdle(id)).isEqualTo("error");
		JsonNode state = send(get(URL + "/" + id + "/import"), 200);
		assertThat(state.get("error").asString()).startsWith("소리를 읽을 수 없는 파일입니다.");
		verify(minutes, never()).finish(id);
		verify(followup, never()).afterMeeting(id);
		JsonNode meeting = send(get(URL + "/" + id), 200);
		assertThat(meeting.get("title").asString()).isEqualTo("메모");
		// 재생용 파일이 만들어지지 않았으므로 녹음이 없는 회의다.
		assertThat(meeting.get("hasAudio").asBoolean()).isFalse();
		assertThat(jdbc.queryForObject("select audio_path from meetings where id = ?", String.class, id)).isNull();
		try (Stream<Path> left = Files.list(dir.resolve("녹음"))) {
			assertThat(left).isEmpty();
		}
		send(delete(URL + "/" + id), 204);
	}

	@Test
	@DisplayName("변환 도구가 없으면 이유를 알리고, 올린 원본은 지운다")
	void import_ffmpeg_없음() throws Exception {
		assumeTrue(!hasFfmpeg(), "ffmpeg가 있어 건너뛴다");

		int id = upload("회의.mp3", null, new byte[] { 1, 2, 3 });

		assertThat(waitUntilIdle(id)).isEqualTo("error");
		assertThat(send(get(URL + "/" + id + "/import"), 200).get("error").asString()).contains("ffmpeg");
		try (Stream<Path> left = Files.list(Path.of(dataDir, "imports"))) {
			assertThat(left).isEmpty();
		}
	}

	@Test
	@DisplayName("빈 파일이나 이름 없는 요청은 받지 않고 회의도 만들지 않는다")
	void import_잘못된_요청() throws Exception {
		Integer before = jdbc.queryForObject("select count(*) from meetings", Integer.class);

		JsonNode error = send(post(URL + "/import").param("name", "빈 파일.mp3")
				.contentType(MediaType.APPLICATION_OCTET_STREAM).content(new byte[0]), 400);
		assertThat(error.get("message").asString()).isEqualTo("빈 파일입니다.");
		send(post(URL + "/import").contentType(MediaType.APPLICATION_OCTET_STREAM).content(new byte[] { 1 }), 400);

		assertThat(jdbc.queryForObject("select count(*) from meetings", Integer.class)).isEqualTo(before);
	}

	@Test
	@DisplayName("가져온 회의가 아니면 처리 상태가 비어 있다")
	void state_없음() throws Exception {
		assertThat(send(get(URL + "/2147483647/import"), 200)).isNull();
	}
}
