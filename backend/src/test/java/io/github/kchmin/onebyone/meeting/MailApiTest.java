package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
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
import io.github.kchmin.onebyone.ai.AiException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.SettingsStore;
import io.github.kchmin.onebyone.stt.SttEngine;
import io.github.kchmin.onebyone.stt.SttStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 회의 결과 메일 초안을 테스트용 DB에서 확인한다. 글쓰기 모델은 부르지 않고 정해 둔 글을 돌려준다. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class MailApiTest {

	private static final String URL = "/api/meetings";
	private static final String MINUTES = "## 요약\n견적서를 논의했다.\n\n## 할 일\n- 김민수: 견적서 보내기";
	private static final String MAIL = "제목: [회의 결과] 주간 회의\n\n안녕하세요.\n\n■ 요약\n견적서를 논의했습니다.\n\n감사합니다.";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private FollowupService followup;

	@Autowired
	private SettingsStore settings;

	@MockitoSpyBean
	private EventHub hub;

	@MockitoBean
	private AiService ai;

	@MockitoBean
	private SttEngine stt;

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final List<Integer> created = new ArrayList<>();

	@BeforeEach
	void setUp() {
		when(stt.status()).thenReturn(new SttStatus(SttStatus.STOPPED, null));
	}

	/** 초안은 다른 연결에서 쓰므로 @Transactional로 되돌릴 수 없다. 만든 회의를 직접 지운다. */
	@AfterEach
	void cleanUp() {
		for (Integer id : created) {
			jdbc.update("delete from meetings where id = ?", id);
		}
	}

	private JsonNode send(MockHttpServletRequestBuilder request, int expected) throws Exception {
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private int meeting(String title, String minutes) throws Exception {
		int id = send(json(post(URL), "{\"title\":\"" + title + "\"}"), 201).get("id").intValue();
		created.add(id);
		jdbc.update("update meetings set minutes = ? where id = ?", minutes, id);
		return id;
	}

	private String mailOf(int id) {
		return jdbc.queryForObject("select followup_mail from meetings where id = ?", String.class, id);
	}

	private JsonNode waitUntilDone(int id) throws Exception {
		for (int i = 0; i < 100; i++) {
			JsonNode jobs = send(get(URL + "/" + id + "/jobs"), 200);
			if (jobs.size() == 1 && !jobs.get(0).get("running").asBoolean()) {
				return jobs.get(0);
			}
			Thread.sleep(50);
		}
		throw new AssertionError("메일 초안 쓰기가 끝나지 않았다");
	}

	@Test
	@DisplayName("초안 쓰기: 회의 정보와 회의록을 모델에 주고, 쓴 글을 저장한다 (코드 블록 표시는 벗긴다)")
	void write() throws Exception {
		int id = meeting("주간 회의", MINUTES);
		Instant start = Instant.parse("2026-12-01T05:30:00Z");
		send(json(patch(URL + "/" + id),
				"{\"startedAt\":\"" + start + "\",\"place\":\"3층 회의실\",\"attendees\":[\"김민수\",\"이영희\"]}"), 200);
		when(ai.generate(any())).thenAnswer(call -> {
			GenerateRequest request = call.getArgument(0);
			request.onText().accept("제목: [회의 결과]");
			return "```\n" + MAIL + "\n```";
		});

		send(post(URL + "/" + id + "/mail"), 202);

		JsonNode job = waitUntilDone(id);
		assertThat(job.get("job").asString()).isEqualTo("mail");
		assertThat(job.get("error").isNull()).isTrue();
		assertThat(mailOf(id)).isEqualTo(MAIL);
		assertThat(send(get(URL + "/" + id), 200).get("followupMail").asString()).isEqualTo(MAIL);

		ArgumentCaptor<GenerateRequest> request = ArgumentCaptor.forClass(GenerateRequest.class);
		verify(ai).generate(request.capture());
		assertThat(request.getValue().system()).startsWith("당신은 회의 결과를 참석자에게 공유하는 메일을 쓰는 담당자입니다.")
				.contains("■ 결정 사항").endsWith("감사합니다.");
		String when = DateTimeFormatter.ofPattern("yyyy년 M월 d일 a h:mm", Locale.KOREAN)
				.format(start.atZone(ZoneId.systemDefault()));
		assertThat(request.getValue().user()).isEqualTo("[회의 정보]\n제목: 주간 회의\n일시: " + when
				+ "\n장소: 3층 회의실\n참석자: 김민수, 이영희\n\n[회의록]\n" + MINUTES);
		// 쓰기 시작, 쓰는 중인 글, 끝
		verify(hub).publish("meetingJob", new MeetingJobState(id, "mail", true, "", null));
		verify(hub).publish("meetingJob", new MeetingJobState(id, "mail", true, "제목: [회의 결과]", null));
		verify(hub).publish("meetingJob", new MeetingJobState(id, "mail", false, null, null));
	}

	@Test
	@DisplayName("일시 표기는 기존 앱과 같다: 2026년 12월 1일 오후 2:30")
	void write_일시() throws Exception {
		int id = meeting("일시 회의", MINUTES);
		// 이 PC의 시간대로 12월 1일 14시 30분
		Instant start = java.time.LocalDateTime.of(2026, 12, 1, 14, 30).atZone(ZoneId.systemDefault()).toInstant();
		send(json(patch(URL + "/" + id), "{\"startedAt\":\"" + start + "\"}"), 200);
		when(ai.generate(any())).thenReturn(MAIL);

		send(post(URL + "/" + id + "/mail"), 202);
		waitUntilDone(id);

		ArgumentCaptor<GenerateRequest> request = ArgumentCaptor.forClass(GenerateRequest.class);
		verify(ai).generate(request.capture());
		// 장소와 참석자가 없으면 그 줄은 넣지 않는다.
		assertThat(request.getValue().user())
				.startsWith("[회의 정보]\n제목: 일시 회의\n일시: 2026년 12월 1일 오후 2:30\n\n[회의록]\n");
	}

	@Test
	@DisplayName("회의록이 없으면 쓰지 않고 이유를 알린다")
	void write_회의록_없음() throws Exception {
		int id = meeting("빈 회의", "  ");

		send(post(URL + "/" + id + "/mail"), 202);

		assertThat(waitUntilDone(id).get("error").asString()).isEqualTo("회의록이 없어 메일을 쓸 수 없습니다.");
		verify(ai, never()).generate(any());
		send(post(URL + "/2147483647/mail"), 404);
	}

	@Test
	@DisplayName("모델이 실패하면 이유를 상태에 남기고, 있던 초안은 그대로 둔다. 다시 쓰면 된다")
	void write_실패() throws Exception {
		int id = meeting("실패 회의", MINUTES);
		jdbc.update("update meetings set followup_mail = '예전 초안' where id = ?", id);
		when(ai.generate(any())).thenThrow(new AiException("Ollama에 연결할 수 없습니다.")).thenReturn(MAIL);

		send(post(URL + "/" + id + "/mail"), 202);
		assertThat(waitUntilDone(id).get("error").asString()).isEqualTo("Ollama에 연결할 수 없습니다.");
		assertThat(mailOf(id)).isEqualTo("예전 초안");

		send(post(URL + "/" + id + "/mail"), 202);
		for (int i = 0; i < 100 && !MAIL.equals(mailOf(id)); i++) {
			Thread.sleep(50);
		}
		assertThat(mailOf(id)).isEqualTo(MAIL);
		assertThat(waitUntilDone(id).get("error").isNull()).isTrue();
	}

	@Test
	@DisplayName("쓰는 중에 다시 쓰라고 해도 한 번만 쓰고, 그동안은 저장할 수 없다")
	void write_쓰는_중() throws Exception {
		int id = meeting("긴 회의", MINUTES);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		when(ai.generate(any())).thenAnswer(call -> {
			started.countDown();
			release.await(10, TimeUnit.SECONDS);
			return MAIL;
		});

		send(post(URL + "/" + id + "/mail"), 202);
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
		try {
			assertThat(send(get(URL + "/" + id + "/jobs"), 200).get(0).get("running").asBoolean()).isTrue();
			send(post(URL + "/" + id + "/mail"), 202);
			assertThat(send(json(put(URL + "/" + id + "/mail"), "{\"text\":\"고친 글\"}"), 400).get("message").asString())
					.isEqualTo("메일 초안을 쓰는 중에는 저장할 수 없습니다.");
		} finally {
			release.countDown();
		}
		waitUntilDone(id);

		verify(ai, times(1)).generate(any());
		assertThat(mailOf(id)).isEqualTo(MAIL);
	}

	@Test
	@DisplayName("고친 초안 저장: 보낸 글 그대로 저장하고, 빈 글이면 비운다")
	void save() throws Exception {
		int id = meeting("저장 회의", MINUTES);
		String edited = "제목: 고친 제목\n\n안녕하세요.\n  들여쓴 줄\n";

		JsonNode saved = send(json(put(URL + "/" + id + "/mail"), mapper.writeValueAsString(Map.of("text", edited))),
				200);

		assertThat(saved.get("followupMail").asString()).isEqualTo(edited);
		assertThat(mailOf(id)).isEqualTo(edited);
		verify(hub, times(2)).publish("meetingChanged", Map.of("id", id));
		send(json(put(URL + "/" + id + "/mail"), "{\"text\":\"\"}"), 200);
		assertThat(mailOf(id)).isEmpty();
		send(json(put(URL + "/2147483647/mail"), "{\"text\":\"가\"}"), 404);
		send(json(put(URL + "/" + id + "/mail"), "{\"text\":3}"), 400);
	}

	@Test
	@DisplayName("회의가 끝나면: 설정이 켜져 있으면 초안을 쓰고 알린다. 꺼져 있거나 회의록이 없으면 쓰지 않는다")
	void afterMeeting() throws Exception {
		int id = meeting("자동 메일 회의", MINUTES);
		int empty = meeting("회의록 없는 회의", "");
		when(ai.generate(any())).thenReturn(MAIL);
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), base.recordingsDir(),
				new AppSettings.After(false, false, false)));
		followup.afterMeeting(id);
		verify(ai, never()).generate(any());

		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), base.recordingsDir(),
				new AppSettings.After(false, true, false)));
		followup.afterMeeting(empty);
		verify(ai, never()).generate(any());

		followup.afterMeeting(id);

		// 다 쓸 때까지 기다렸다가 알린다.
		assertThat(mailOf(id)).isEqualTo(MAIL);
		verify(hub).publish("notice", Map.of("message", "\"자동 메일 회의\" 회의 정리를 마쳤습니다: 결과 메일 초안 작성"));
	}

	@Test
	@DisplayName("회의가 끝나면: 초안 쓰기가 실패하면 알리지 않는다")
	void afterMeeting_실패() throws Exception {
		int id = meeting("자동 메일 실패 회의", MINUTES);
		when(ai.generate(any())).thenThrow(new AiException("모델이 없습니다."));
		AppSettings base = settings.get();
		settings.save(new AppSettings(base.ollama(), base.ai(), base.stt(), base.recordingsDir(),
				new AppSettings.After(false, true, false)));

		followup.afterMeeting(id);

		assertThat(send(get(URL + "/" + id + "/jobs"), 200).get(0).get("error").asString()).isEqualTo("모델이 없습니다.");
		verify(hub, never()).publish(org.mockito.ArgumentMatchers.eq("notice"), any());
	}
}
