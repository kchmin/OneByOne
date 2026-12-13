package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.github.kchmin.onebyone.TestDatabase;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 발언자 구분을 테스트용 DB에서 확인한다. 엔진(ffmpeg, sherpa-onnx)은 돌리지 않고 정해 둔 출력을 돌려준다.
 * 엔진 폴더에는 빈 파일만 둬서 "설치돼 있다"고 보게 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class DiarizeApiTest {

	private static final String URL = "/api/meetings";
	private static Path engine;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
		engine = Files.createTempDirectory("onebyone-engine");
		registry.add("onebyone.engine-dir", engine::toString);
	}

	@TempDir
	Path dir;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DiarizeService diarizer;

	@Autowired
	private FollowupService followup;

	@Autowired
	private SettingsStore settings;

	@Value("${onebyone.data-dir}")
	private String dataDir;

	@MockitoSpyBean
	private EventHub hub;

	@MockitoBean
	private AiService ai;

	@MockitoBean
	private SttEngine stt;

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final List<Integer> created = new ArrayList<>();
	private final List<List<String>> commands = new ArrayList<>();
	private String engineOutput = "0.0 -- 5.0 speaker_01\n5.0 -- 9.0 speaker_00\n";
	private int engineCode;

	@BeforeEach
	void setUp() throws Exception {
		when(stt.status()).thenReturn(new SttStatus(SttStatus.STOPPED, null));
		for (String file : List.of("sherpa/bin/bin/sherpa-onnx-offline-speaker-diarization.exe", "sherpa/seg/model.onnx",
				"sherpa/models/embedding.onnx", "ffmpeg/ffmpeg.exe")) {
			Path path = engine.resolve(file);
			Files.createDirectories(path.getParent());
			if (!Files.exists(path)) {
				Files.createFile(path);
			}
		}
		diarizer.setRunner(command -> {
			commands.add(command);
			if (command.get(0).endsWith("ffmpeg.exe")) {
				// 변환한 척 WAV 파일을 만든다.
				try {
					Files.write(Path.of(command.get(command.size() - 1)), new byte[] { 1 });
				} catch (Exception ex) {
					throw new IllegalStateException(ex);
				}
				return new DiarizeService.Result(0, "");
			}
			return new DiarizeService.Result(engineCode, engineOutput);
		});
	}

	/** 발언자 구분은 다른 연결에서 하므로 @Transactional로 되돌릴 수 없다. 만든 회의를 직접 지운다. */
	@AfterEach
	void cleanUp() {
		for (Integer id : created) {
			jdbc.update("delete from tasks where meeting_id = ?", id);
			jdbc.update("delete from meetings where id = ?", id);
		}
	}

	private JsonNode send(MockHttpServletRequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	/** 녹음 파일과 발언 셋(0~4초, 5~8초, 20~21초)이 있는 회의 */
	private int meeting(String title) throws Exception {
		int id = send(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"" + title + "\"}"), 201)
				.get("id").intValue();
		created.add(id);
		Path audio = dir.resolve("audio-" + id + ".webm");
		Files.write(audio, new byte[] { 1, 2, 3 });
		jdbc.update("update meetings set audio_path = ?, status = 'done' where id = ?", audio.toString(), id);
		for (int[] time : new int[][] { { 0, 4000 }, { 5000, 8000 }, { 20_000, 21_000 } }) {
			jdbc.update("insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, ?, ?, '발언')",
					id, time[0], time[1]);
		}
		return id;
	}

	private List<Integer> speakers(int id) {
		return jdbc.queryForList("select speaker from transcript_segments where meeting_id = ? order by start_ms",
				Integer.class, id);
	}

	private JsonNode waitUntilDone(int id) throws Exception {
		for (int i = 0; i < 100; i++) {
			JsonNode jobs = send(get(URL + "/" + id + "/jobs"), 200);
			if (jobs.size() == 1 && !jobs.get(0).get("running").asBoolean()) {
				return jobs.get(0);
			}
			Thread.sleep(50);
		}
		throw new AssertionError("발언자 구분이 끝나지 않았다");
	}

	@Test
	@DisplayName("발언자 구분: 녹음을 WAV로 바꿔 엔진에 주고, 발언마다 발언자 번호를 적는다 (처음 말한 순서대로 1부터)")
	void diarize() throws Exception {
		int id = meeting("두 사람 회의");
		jdbc.update("insert into meeting_speakers (meeting_id, speaker, name) values (?, 1, '예전 이름')", id);
		assertThat(send(get(URL + "/" + id + "/jobs"), 200)).isEmpty();

		send(post(URL + "/" + id + "/diarize"), 202);

		JsonNode job = waitUntilDone(id);
		assertThat(job.get("job").asString()).isEqualTo("diarize");
		assertThat(job.get("error").isNull()).isTrue();
		// 엔진의 01번이 먼저 말했으므로 1번, 00번이 2번. 어느 구간과도 멀리 떨어진 발언은 비워 둔다.
		List<Integer> expected = new ArrayList<>(List.of(1, 2));
		expected.add(null);
		assertThat(speakers(id)).isEqualTo(expected);
		// 번호가 새로 매겨지므로 붙여 둔 이름은 지운다.
		assertThat(jdbc.queryForObject("select count(*) from meeting_speakers where meeting_id = ?", Integer.class, id))
				.isZero();
		assertThat(commands).hasSize(2);
		List<String> convert = commands.get(0);
		assertThat(convert).contains("-ar", "16000", "pcm_s16le").contains(dir.resolve("audio-" + id + ".webm").toString());
		List<String> run = commands.get(1);
		assertThat(run.get(0)).endsWith("sherpa-onnx-offline-speaker-diarization.exe");
		assertThat(run).contains("--clustering.cluster-threshold=0.5")
				.anyMatch(arg -> arg.startsWith("--segmentation.pyannote-model=") && arg.endsWith("model.onnx"))
				.anyMatch(arg -> arg.startsWith("--embedding.model=") && arg.endsWith("embedding.onnx"));
		assertThat(run.get(run.size() - 1)).isEqualTo(convert.get(convert.size() - 1)).endsWith(".wav");
		// 임시 WAV는 남기지 않는다.
		try (Stream<Path> left = Files.list(Path.of(dataDir, "tmp"))) {
			assertThat(left).isEmpty();
		}
		verify(hub).publish("meetingJob", new MeetingJobState(id, "diarize", true, null, null));
		verify(hub).publish("meetingJob", new MeetingJobState(id, "diarize", false, null, null));
		// 회의를 만들 때 한 번, 구분이 끝났을 때 한 번
		verify(hub, org.mockito.Mockito.times(2)).publish("meetingChanged", Map.of("id", id));
		JsonNode meeting = send(get(URL + "/" + id), 200);
		assertThat(meeting.get("segments").get(1).get("speaker").intValue()).isEqualTo(2);
	}

	@Test
	@DisplayName("인원수를 주면 그 수로 나누게 한다")
	void diarize_인원수() throws Exception {
		int id = meeting("세 사람 회의");

		send(post(URL + "/" + id + "/diarize").param("count", "3"), 202);
		waitUntilDone(id);

		assertThat(commands.get(1)).contains("--clustering.num-clusters=3")
				.noneMatch(arg -> arg.startsWith("--clustering.cluster-threshold"));
		send(post(URL + "/" + id + "/diarize").param("count", "21"), 400);
		send(post(URL + "/" + id + "/diarize").param("count", "-1"), 400);
	}

	@Test
	@DisplayName("엔진이 실패하면 이유를 상태에 남기고 발언자는 그대로 둔다")
	void diarize_실패() throws Exception {
		int id = meeting("실패 회의");
		jdbc.update("update transcript_segments set speaker = 1 where meeting_id = ?", id);
		engineCode = 1;
		engineOutput = "모델을 읽지 못했다\nfailed to load model";

		send(post(URL + "/" + id + "/diarize"), 202);

		assertThat(waitUntilDone(id).get("error").asString()).isEqualTo("발언자 구분 엔진 오류 (코드 1). failed to load model");
		assertThat(speakers(id)).containsExactly(1, 1, 1);
	}

	@Test
	@DisplayName("녹음 파일이 없거나, 녹음 중이거나, 없는 회의면 구분하지 않는다")
	void diarize_거절() throws Exception {
		int id = meeting("녹음 없는 회의");
		jdbc.update("update meetings set audio_path = null where id = ?", id);

		send(post(URL + "/" + id + "/diarize"), 202);
		assertThat(waitUntilDone(id).get("error").asString()).isEqualTo("녹음 파일이 없어 발언자를 구분할 수 없습니다.");
		assertThat(commands).isEmpty();

		send(post(URL + "/2147483647/diarize"), 404);

		int recording = send(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"녹음 중\"}"), 201)
				.get("id").intValue();
		created.add(recording);
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), dir.resolve("녹음").toString(), base.after()));
		send(post(URL + "/" + recording + "/recording/start"), 204);
		try {
			assertThat(send(post(URL + "/" + recording + "/diarize"), 400).get("message").asString())
					.isEqualTo("녹음 중에는 발언자를 구분할 수 없습니다.");
		} finally {
			send(post(URL + "/" + recording + "/recording/stop?durationMs=1"), 200);
		}
	}

	@Test
	@DisplayName("이름 붙이기: 발언자 번호에 이름을 붙이고, 고치고, 빈 이름이면 지운다")
	void renameSpeaker() throws Exception {
		int id = meeting("이름 붙일 회의");
		jdbc.update("update transcript_segments set speaker = 1 where meeting_id = ?", id);

		JsonNode named = send(put(URL + "/" + id + "/speakers/1").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"  김민수 \"}"), 200);
		assertThat(named.get("speakerNames").get("1").asString()).isEqualTo("김민수");
		assertThat(jdbc.queryForObject("select name from meeting_speakers where meeting_id = ? and speaker = 1",
				String.class, id)).isEqualTo("김민수");

		send(put(URL + "/" + id + "/speakers/1").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"이영희\"}"),
				200);
		assertThat(jdbc.queryForList("select name from meeting_speakers where meeting_id = ?", String.class, id))
				.containsExactly("이영희");

		JsonNode cleared = send(put(URL + "/" + id + "/speakers/1").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"  \"}"), 200);
		assertThat(cleared.get("speakerNames").size()).isZero();
		send(put(URL + "/2147483647/speakers/1").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"가\"}"),
				404);
	}

	@Test
	@DisplayName("회의가 끝나면: 설정이 켜져 있으면 발언자를 구분하고 알린다. 꺼져 있으면 하지 않는다")
	void afterMeeting() throws Exception {
		int id = meeting("자동 구분 회의");
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), base.recordingsDir(),
				new AppSettings.After(false, false, false)));
		followup.afterMeeting(id);
		assertThat(commands).isEmpty();

		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), base.recordingsDir(),
				new AppSettings.After(false, false, true)));
		followup.afterMeeting(id);

		// 끝날 때까지 기다렸다가 알린다.
		assertThat(speakers(id).subList(0, 2)).containsExactly(1, 2);
		verify(hub).publish("notice", Map.of("message", "\"자동 구분 회의\" 회의 정리를 마쳤습니다: 발언자 구분"));
		// 시작과 끝
		verify(hub, org.mockito.Mockito.times(2)).publish(eq("meetingJob"), any());
	}
}
