package io.github.kchmin.onebyone.meeting;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.Cancel;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.realtime.EventHub;

/** 참석자에게 보낼 회의 결과 메일의 초안을 쓴다. 기존 앱 followup.ts의 writeMail을 옮겼다. */
@Service
public class MailService {

	private static final String PROMPT = """
			당신은 회의 결과를 참석자에게 공유하는 메일을 쓰는 담당자입니다.
			[회의 정보]와 [회의록]만으로 회의 결과 공유 메일을 작성합니다.

			규칙:
			- 회의록에 있는 내용만 쓰고, 없는 사실·날짜·이름·약속을 지어내지 않습니다.
			- 받는 사람 이름을 따로 부르지 않고 "안녕하세요."로 시작합니다. 보내는 사람 이름도 쓰지 않습니다.
			- 정중하고 간결한 한국어 업무 메일 문체로 씁니다. 표는 쓰지 않습니다.
			- 회의록에서 "없음"인 항목은 메일에서 뺍니다.
			- 설명이나 머리말 없이 아래 형식의 결과만 출력합니다.

			형식:
			제목: [회의 결과] (회의 제목)

			안녕하세요.
			(회의 일시와 제목을 밝히는 한 문장)

			■ 요약
			(2~3문장)

			■ 결정 사항
			- ...

			■ 할 일
			- 담당자: 할 일 (기한)

			(확인을 부탁하는 맺음말 한 문장)
			감사합니다.""";

	/** 쓰는 중인 글을 화면에 알리는 간격 */
	private static final long EMIT_MS = 250;
	/** 기존 앱의 toLocaleString('ko-KR', 긴 날짜와 짧은 시각)과 같은 모양: 2026년 12월 13일 오후 4:46 */
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy년 M월 d일 a h:mm",
			Locale.KOREAN);

	private static final Logger log = LoggerFactory.getLogger(MailService.class);

	private final MeetingReader reader;
	private final AiService ai;
	private final JdbcTemplate jdbc;
	private final EventHub hub;
	private final Map<Integer, MeetingJobState> states = new ConcurrentHashMap<>();

	public MailService(MeetingReader reader, AiService ai, JdbcTemplate jdbc, EventHub hub) {
		this.reader = reader;
		this.ai = ai;
		this.jdbc = jdbc;
		this.hub = hub;
	}

	public Optional<MeetingJobState> state(Integer meetingId) {
		return Optional.ofNullable(states.get(meetingId));
	}

	public boolean isRunning(Integer meetingId) {
		return state(meetingId).map(MeetingJobState::running).orElse(false);
	}

	private void set(Integer meetingId, boolean running, String text, String error) {
		MeetingJobState state = new MeetingJobState(meetingId, MeetingJobState.MAIL, running, text, error);
		states.put(meetingId, state);
		hub.publish(MeetingJobState.EVENT, state);
	}

	/** 기다리지 않고 초안을 쓰기 시작한다. 진행 상태는 meetingJob 이벤트로 알린다. */
	public void start(Integer meetingId) {
		Thread.ofVirtual().name("mail-" + meetingId).start(() -> write(meetingId));
	}

	/**
	 * 회의 결과 메일 초안을 쓰고, 다 쓸 때까지 기다린다. 이미 쓰는 중이면 아무것도 하지 않는다.
	 * 실패해도 예외를 던지지 않고 이유를 상태에 남긴다.
	 */
	public void write(Integer meetingId) {
		MeetingResponse meeting = reader.find(meetingId).orElse(null);
		if (meeting == null) {
			return;
		}
		boolean[] started = { false };
		states.compute(meetingId, (id, current) -> {
			if (current != null && current.running()) {
				return current;
			}
			started[0] = true;
			return new MeetingJobState(id, MeetingJobState.MAIL, true, "", null);
		});
		if (!started[0]) {
			return;
		}
		if (meeting.minutes().isBlank()) {
			set(meetingId, false, null, "회의록이 없어 메일을 쓸 수 없습니다.");
			return;
		}
		hub.publish(MeetingJobState.EVENT, states.get(meetingId));
		try {
			String info = Stream
					.of("제목: " + meeting.title(),
							"일시: " + DATE_TIME.format(meeting.startedAt().atZone(ZoneId.systemDefault())),
							meeting.place().isEmpty() ? null : "장소: " + meeting.place(),
							meeting.attendees().isEmpty() ? null : "참석자: " + String.join(", ", meeting.attendees()))
					.filter(Objects::nonNull).collect(Collectors.joining("\n"));
			long[] last = { 0 };
			String text = ai.generate(new GenerateRequest(PROMPT,
					"[회의 정보]\n" + info + "\n\n[회의록]\n" + meeting.minutes(), full -> {
						long now = System.currentTimeMillis();
						if (now - last[0] < EMIT_MS) {
							return;
						}
						last[0] = now;
						set(meetingId, true, full, null);
					}, new Cancel()));
			save(meetingId, MinutesText.stripFences(text == null ? "" : text));
			set(meetingId, false, null, null);
			hub.publish(MeetingController.CHANGED, Map.of("id", meetingId));
		} catch (RuntimeException ex) {
			log.error("회의 결과 메일 작성 실패 (회의 {}): {}", meetingId, ex.getMessage());
			set(meetingId, false, null, String.valueOf(ex.getMessage()));
		}
	}

	/** 초안을 저장한다. (화면에서 고친 것도 이것으로 저장한다) */
	public void save(Integer meetingId, String text) {
		jdbc.update("update meetings set followup_mail = ?, updated_at = now() where id = ?", text, meetingId);
	}
}
