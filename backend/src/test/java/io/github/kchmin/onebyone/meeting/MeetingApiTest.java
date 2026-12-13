package io.github.kchmin.onebyone.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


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
import org.springframework.transaction.annotation.Transactional;

import io.github.kchmin.onebyone.TestDatabase;
import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 회의 API를 테스트용 DB에서 확인한다. 테스트가 끝나면 바꾼 것을 되돌린다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")
class MeetingApiTest {

	private static final String URL = "/api/meetings";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		TestDatabase.register(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	private final JsonMapper mapper = JsonMapper.builder().build();

	private JsonNode send(MockHttpServletRequestBuilder request, String json, int expected) throws Exception {
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		String body = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
		entityManager.flush();
		entityManager.clear();
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private List<String> texts(JsonNode array) {
		return array.valueStream().map(JsonNode::asString).toList();
	}

	@Test
	@DisplayName("회의를 만들면 초안 상태이고, 일시는 DB에 같은 순간으로 들어간다")
	void create_기본값과_일시() throws Exception {
		JsonNode created = send(post(URL),
				"{\"title\":\"  주간 회의  \",\"place\":\"3층\",\"startedAt\":\"2031-04-05T01:30:00Z\",\"attendees\":[\"김하나\",\" 이두리 \",\"김하나\",\"\"]}",
				201);

		int id = created.get("id").intValue();
		assertThat(created.get("title").asString()).isEqualTo("주간 회의");
		assertThat(created.get("status").asString()).isEqualTo("draft");
		assertThat(created.get("startedAt").asString()).isEqualTo("2031-04-05T01:30:00Z");
		assertThat(created.get("endedAt").isNull()).isTrue();
		assertThat(created.get("hasAudio").booleanValue()).isFalse();
		assertThat(texts(created.get("attendees"))).containsExactly("김하나", "이두리");
		assertThat(created.get("attendeeCount").intValue()).isEqualTo(2);
		assertThat(created.get("segments")).isEmpty();
		assertThat(created.get("minutes").asString()).isEmpty();
		assertThat(created.has("audioPath")).isFalse();
		assertThat(jdbc.queryForObject(
				"select to_char(started_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI') from meetings where id = ?", String.class,
				id)).isEqualTo("2031-04-05 01:30");
	}

	@Test
	@DisplayName("제목이 없으면 '새 회의'로 만들고, 고칠 때 비우면 '제목 없는 회의'가 된다")
	void title_기본값() throws Exception {
		JsonNode created = send(post(URL), null, 201);
		assertThat(created.get("title").asString()).isEqualTo("새 회의");
		assertThat(created.get("startedAt").isNull()).isFalse();

		JsonNode renamed = send(patch(URL + "/" + created.get("id").intValue()), "{\"title\":\"  \"}", 200);
		assertThat(renamed.get("title").asString()).isEqualTo("제목 없는 회의");
	}

	@Test
	@DisplayName("보낸 항목만 바뀐다")
	void update_보낸_항목만() throws Exception {
		int id = send(post(URL), "{\"title\":\"원래\",\"place\":\"원래 장소\",\"attendees\":[\"김하나\"]}", 201).get("id").intValue();

		JsonNode updated = send(patch(URL + "/" + id),
				"{\"location\":\"본사\",\"minutes\":\"## 결정\\n- 하기로 함\",\"endedAt\":\"2031-04-05T03:00:00Z\"}", 200);

		assertThat(updated.get("title").asString()).isEqualTo("원래");
		assertThat(updated.get("place").asString()).isEqualTo("원래 장소");
		assertThat(updated.get("location").asString()).isEqualTo("본사");
		assertThat(updated.get("minutes").asString()).isEqualTo("## 결정\n- 하기로 함");
		assertThat(updated.get("endedAt").asString()).isEqualTo("2031-04-05T03:00:00Z");
		assertThat(texts(updated.get("attendees"))).containsExactly("김하나");

		assertThat(send(patch(URL + "/" + id), "{\"endedAt\":null}", 200).get("endedAt").isNull()).isTrue();
		send(patch(URL + "/" + id), "{\"startedAt\":null}", 400);
		send(patch(URL + "/" + id), "{\"attendees\":\"김하나\"}", 400);
		send(patch(URL + "/-1"), "{\"title\":\"x\"}", 404);
		send(get(URL + "/-1"), null, 404);
	}

	@Test
	@DisplayName("참석자는 적은 순서대로 통째로 바뀌고, 처음 나온 이름은 자동 완성 목록에 들어간다")
	void attendees_순서와_people() throws Exception {
		int id = send(post(URL), "{\"attendees\":[\"테스트참석자나\",\"테스트참석자가\"]}", 201).get("id").intValue();

		JsonNode updated = send(patch(URL + "/" + id), "{\"attendees\":[\"테스트참석자다\",\"테스트참석자나\"]}", 200);

		assertThat(texts(updated.get("attendees"))).containsExactly("테스트참석자다", "테스트참석자나");
		assertThat(jdbc.queryForList(
				"select p.name from meeting_attendees a join people p on p.id = a.person_id where a.meeting_id = ? order by a.position",
				String.class, id)).containsExactly("테스트참석자다", "테스트참석자나");
		// 참석자에서 뺀 이름도 자동 완성 목록에는 남는다.
		List<String> people = texts(send(get("/api/people"), null, 200));
		assertThat(people).contains("테스트참석자가", "테스트참석자나", "테스트참석자다").isSorted();
		assertThat(jdbc.queryForObject("select count(*) from people where name = '테스트참석자나'", Integer.class)).isEqualTo(1);

		assertThat(send(patch(URL + "/" + id), "{\"attendees\":[]}", 200).get("attendeeCount").intValue()).isZero();
	}

	@Test
	@DisplayName("회의를 열면 받아 적은 글이 시간순으로, 발언자 이름과 함께 온다")
	void get_받아_적은_글과_발언자() throws Exception {
		int id = send(post(URL), "{\"title\":\"녹음한 회의\"}", 201).get("id").intValue();
		jdbc.update("insert into transcript_segments (meeting_id, start_ms, end_ms, text, speaker) values (?, 5000, 7000, '둘째 발언', 2)", id);
		jdbc.update("insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, 1000, 3000, '첫 발언')", id);
		jdbc.update("insert into meeting_speakers (meeting_id, speaker, name) values (?, 2, '이두리')", id);
		jdbc.update("update meetings set followup_mail = '메일 초안', audio_duration_ms = 7000 where id = ?", id);

		JsonNode meeting = send(get(URL + "/" + id), null, 200);

		assertThat(meeting.get("segments").valueStream().map(s -> s.get("text").asString()).toList()).containsExactly("첫 발언",
				"둘째 발언");
		assertThat(meeting.get("segments").get(0).get("speaker").isNull()).isTrue();
		assertThat(meeting.get("segments").get(1).get("speaker").intValue()).isEqualTo(2);
		assertThat(meeting.get("segments").get(1).get("startMs").intValue()).isEqualTo(5000);
		assertThat(meeting.get("speakerNames").get("2").asString()).isEqualTo("이두리");
		assertThat(meeting.get("followupMail").asString()).isEqualTo("메일 초안");
		assertThat(meeting.get("audioDurationMs").intValue()).isEqualTo(7000);
	}

	@Test
	@DisplayName("목록은 최근 회의부터 나오고, 제목·장소·참석자·회의록·발언에서 찾는다")
	void list_찾기() throws Exception {
		String word = "코끼리찾기";
		int byTitle = send(post(URL), "{\"title\":\"" + word + " 회의\",\"startedAt\":\"2031-01-01T00:00:00Z\"}", 201).get("id").intValue();
		int byAttendee = send(post(URL), "{\"title\":\"참석자\",\"attendees\":[\"" + word + "\"],\"startedAt\":\"2031-01-03T00:00:00Z\"}", 201).get("id").intValue();
		int bySegment = send(post(URL), "{\"title\":\"발언\",\"startedAt\":\"2031-01-02T00:00:00Z\"}", 201).get("id").intValue();
		jdbc.update("insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, 0, 1000, ?)", bySegment, "그 " + word + " 건은");
		int other = send(post(URL), "{\"title\":\"상관없는 회의\",\"startedAt\":\"2031-01-04T00:00:00Z\"}", 201).get("id").intValue();

		JsonNode found = send(get(URL).param("q", " " + word + " "), null, 200);
		assertThat(found.valueStream().map(m -> m.get("id").intValue()).toList()).containsExactly(byAttendee, bySegment, byTitle);
		assertThat(found.get(0).get("attendeeCount").intValue()).isEqualTo(1);
		assertThat(found.get(0).has("minutes")).isFalse();

		List<Integer> all = send(get(URL), null, 200).valueStream().map(m -> m.get("id").intValue()).toList();
		assertThat(all).containsSubsequence(other, byAttendee, bySegment, byTitle);
		assertThat(send(get(URL).param("q", "100%" + word), null, 200)).isEmpty();
	}

	@Test
	@DisplayName("회의를 지우면 받아 적은 글과 참석자는 지워지고, 그 회의에서 나온 할 일은 남는다")
	void delete_딸린_것() throws Exception {
		int id = send(post(URL), "{\"title\":\"지울 회의\",\"attendees\":[\"테스트참석자가\"]}", 201).get("id").intValue();
		jdbc.update("insert into transcript_segments (meeting_id, start_ms, end_ms, text) values (?, 0, 1000, '발언')", id);
		Integer taskId = jdbc.queryForObject("insert into tasks (title, meeting_id) values ('회의에서 나온 일', ?) returning id",
				Integer.class, id);

		send(delete(URL + "/" + id), null, 204);

		assertThat(jdbc.queryForObject("select count(*) from meetings where id = ?", Integer.class, id)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from transcript_segments where meeting_id = ?", Integer.class, id)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from meeting_attendees where meeting_id = ?", Integer.class, id)).isZero();
		assertThat(jdbc.queryForObject("select meeting_id from tasks where id = ?", Integer.class, taskId)).isNull();
		send(get(URL + "/" + id), null, 404);
		send(delete(URL + "/" + id), null, 204);
	}

	@Test
	@DisplayName("녹음 파일을 듣는다. 일부만 달라고 하면 그 부분만 준다")
	void audio_범위_요청() throws Exception {
		int id = send(post(URL), "{\"title\":\"녹음 있는 회의\"}", 201).get("id").intValue();
		send(get(URL + "/" + id + "/audio"), null, 404);
		Path file = Files.createTempFile("onebyone-audio", ".webm");
		try {
			Files.write(file, new byte[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 });
			jdbc.update("update meetings set audio_path = ?, status = 'done' where id = ?", file.toString(), id);

			assertThat(send(get(URL + "/" + id), null, 200).get("hasAudio").booleanValue()).isTrue();
			byte[] whole = mvc.perform(get(URL + "/" + id + "/audio")).andExpect(status().isOk())
					.andExpect(header().string("Accept-Ranges", "bytes")).andReturn().getResponse().getContentAsByteArray();
			assertThat(whole).hasSize(10);
			byte[] part = mvc.perform(get(URL + "/" + id + "/audio").header("Range", "bytes=2-4"))
					.andExpect(status().isPartialContent()).andExpect(header().string("Content-Range", "bytes 2-4/10"))
					.andReturn().getResponse().getContentAsByteArray();
			assertThat(part).containsExactly(3, 4, 5);
		} finally {
			Files.deleteIfExists(file);
		}
		// 파일이 없어졌으면 찾을 수 없다고 알린다.
		send(get(URL + "/" + id + "/audio"), null, 404);
	}
}
