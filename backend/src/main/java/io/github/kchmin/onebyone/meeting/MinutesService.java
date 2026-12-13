package io.github.kchmin.onebyone.meeting;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.ai.AiCancelledException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.Cancel;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.realtime.EventHub;
import jakarta.annotation.PreDestroy;

/**
 * 받아 적은 발언으로 회의록을 쓴다. 기존 앱의 minutes.ts를 옮겼다.
 * 녹음 중에는 발언이 쌓일 때마다 고쳐 쓰고, 녹음이 끝나면 남은 발언까지 반영한다.
 * 어디까지 반영했는지는 meetings.minutes_segment_id에 적는다.
 */
@Service
public class MinutesService {

	/** 쓰는 중인 글과 상태를 알린다. (기존 앱의 onMinutes) */
	public static final String STATE_EVENT = "minutes";

	/** 녹음 중에는 새 발언이 이만큼 쌓였을 때만 회의록을 갱신한다. */
	static final int LIVE_MIN_CHARS = 200;
	/** 한 번의 모델 호출에 넣는 발언 기록 분량 */
	static final int BATCH_CHARS = 3000;
	/** 쓰는 중인 글을 화면에 알리는 간격 */
	private static final long EMIT_MS = 250;

	static final String SYSTEM_PROMPT = """
			당신은 회의 내용을 정확하게 정리하는 회의록 작성 담당자입니다.
			음성 인식으로 받아 적은 발언 기록을 바탕으로 회의록을 작성합니다.

			규칙:
			- 발언 기록에 있는 내용만 쓰고, 없는 사실을 지어내지 않습니다.
			- 음성 인식 오류로 보이는 단어는 문맥에 맞게 바로잡습니다.
			- 핵심만 간결한 한국어 문장으로 씁니다. 표는 쓰지 않고 글머리표(-)만 씁니다.
			- 아래 형식의 회의록 본문만 출력하고, 인사말이나 설명은 붙이지 않습니다.
			- 해당 내용이 없는 항목에는 "- 없음"이라고 씁니다.
			- 사람 이름은 발언 기록이나 회의 정보의 참석자에 실제로 나온 이름만 씁니다. 이름을 절대 지어내지 않습니다.
			- 발언 앞에 "이름:"이 붙어 있으면 그 사람이 한 말입니다. "화자 1"처럼 번호만 있는 표기는 이름이 아니므로 회의록에 옮겨 쓰지 않습니다.
			- 할 일에는 회의에서 누군가 맡기거나 하겠다고 실제로 말한 일만 적습니다. 설명이나 안내 내용은 할 일이 아닙니다.
			- 담당자 이름이 발언에 나오지 않았으면 이름 없이 할 일만 적습니다.
			- 결정 사항에는 회의에서 실제로 정한 것만 적습니다. 강의, 발표, 설명처럼 결정이나 할 일이 없는 내용이면 "- 없음"이라고 씁니다.
			- 기한과 날짜는 발언에 나온 표현 그대로 쓰고(예: "이번 주 금요일"), 날짜를 계산하거나 추측하지 않습니다. 기한 언급이 없으면 기한을 쓰지 않습니다.
			- 일정, 담당, 다음 회의처럼 확정된 내용은 결정 사항에 모두 적습니다.

			형식:
			## 요약
			회의 전체를 2~4문장으로 요약

			## 주요 논의
			- 논의된 내용

			## 결정 사항
			- 결정된 내용

			## 할 일
			- 담당자 이름: 맡은 일 (기한: 발언에 나온 표현)
			- 담당자가 언급되지 않은 일""";

	private static final Logger log = LoggerFactory.getLogger(MinutesService.class);
	/** 기존 앱의 toLocaleString('ko-KR')과 같은 모양: 2026. 12. 13. 오후 4:14:05 */
	static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy. M. d. a h:mm:ss", Locale.KOREAN);

	private final AiService ai;
	private final MeetingReader reader;
	private final JdbcTemplate jdbc;
	private final EventHub hub;
	private final long liveIntervalMs;

	private final Map<Integer, Entry> entries = new ConcurrentHashMap<>();
	private final Map<Integer, ScheduledFuture<?>> timers = new ConcurrentHashMap<>();
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(run -> {
		Thread thread = new Thread(run, "minutes-live");
		thread.setDaemon(true);
		return thread;
	});

	public MinutesService(AiService ai, MeetingReader reader, JdbcTemplate jdbc, EventHub hub,
			@Value("${onebyone.minutes.live-interval-ms:15000}") long liveIntervalMs) {
		this.ai = ai;
		this.reader = reader;
		this.jdbc = jdbc;
		this.hub = hub;
		this.liveIntervalMs = liveIntervalMs;
	}

	/** 회의 하나의 작성 상태. 값은 이 객체를 잠그고 읽고 쓴다. */
	private static final class Entry {
		boolean running;
		String text = "";
		String error;
		Cancel cancel;
		/** 쓰는 중에 들어온 최종 정리 요청 */
		boolean finalQueued;
	}

	private record Cursor(String minutes, int segmentId) {
	}

	private Entry entry(Integer id) {
		return entries.computeIfAbsent(id, key -> new Entry());
	}

	private void emit(Integer id, Entry e) {
		MinutesState state;
		synchronized (e) {
			state = new MinutesState(id, e.running, e.text, e.error);
		}
		hub.publish(STATE_EVENT, state);
	}

	public Optional<MinutesState> state(Integer id) {
		Entry e = entries.get(id);
		if (e == null) {
			return Optional.empty();
		}
		synchronized (e) {
			return Optional.of(new MinutesState(id, e.running, e.text, e.error));
		}
	}

	/** 지금 이 회의의 회의록을 쓰고 있는지 */
	public boolean isRunning(Integer id) {
		return state(id).map(MinutesState::running).orElse(false);
	}

	/** 녹음하는 동안 주기적으로 회의록을 고쳐 쓴다. */
	public void startLive(Integer id) {
		stopLive(id);
		timers.put(id, scheduler.scheduleWithFixedDelay(
				// 글쓰기는 오래 걸리므로 다른 회의의 차례를 막지 않게 따로 돌린다.
				() -> Thread.ofVirtual().start(() -> update(id, false)), liveIntervalMs, liveIntervalMs,
				TimeUnit.MILLISECONDS));
	}

	private void stopLive(Integer id) {
		ScheduledFuture<?> timer = timers.remove(id);
		if (timer != null) {
			timer.cancel(false);
		}
	}

	/** 녹음이 끝난 뒤 남은 발언까지 모두 반영한다. 다 쓸 때까지 기다린다. */
	public void finish(Integer id) {
		stopLive(id);
		update(id, true);
		// 주기적으로 고쳐 쓰던 중이었으면 그 뒤에 이어지는 최종 정리가 끝날 때까지 기다린다.
		Entry e = entry(id);
		synchronized (e) {
			while (e.running || e.finalQueued) {
				try {
					e.wait();
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					return;
				}
			}
		}
	}

	/** 발언 기록 전체로 회의록을 처음부터 다시 만든다. */
	public void regenerate(Integer id) {
		Entry e = entry(id);
		synchronized (e) {
			e.finalQueued = false;
			while (e.running) {
				if (e.cancel != null) {
					e.cancel.cancel();
				}
				try {
					e.wait(50);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					return;
				}
			}
			e.text = "";
		}
		save(id, "", 0);
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
		update(id, true);
	}

	/**
	 * 아직 반영하지 않은 발언을 회의록에 반영한다.
	 *
	 * @param isFinal 남은 발언을 모두 반영할지. 아니면 발언이 충분히 쌓였을 때 한 번만 고쳐 쓴다.
	 */
	void update(Integer id, boolean isFinal) {
		Entry e = entry(id);
		synchronized (e) {
			if (e.running) {
				if (isFinal) {
					e.finalQueued = true;
				}
				return;
			}
			e.running = true;
		}
		boolean announced = false;
		boolean all = isFinal;
		for (;;) {
			announced |= runOnce(id, e, all);
			synchronized (e) {
				if (e.finalQueued) {
					// 쓰는 중에 최종 정리 요청이 들어왔다. 이어서 한다.
					e.finalQueued = false;
					all = true;
					continue;
				}
				e.running = false;
				e.cancel = null;
				e.notifyAll();
				break;
			}
		}
		if (announced) {
			emit(id, e);
		}
	}

	/** @return 화면에 상태를 알렸는지 */
	private boolean runOnce(Integer id, Entry e, boolean isFinal) {
		boolean announced = false;
		synchronized (e) {
			e.error = null;
		}
		try {
			for (;;) {
				Cursor cursor = cursor(id);
				if (cursor == null) {
					break;
				}
				List<SegmentResponse> pending = reader.segments(id).stream()
						.filter(segment -> segment.id() > cursor.segmentId()).toList();
				int chars = pending.stream().mapToInt(segment -> segment.text().length()).sum();
				if (pending.isEmpty() || (!isFinal && chars < LIVE_MIN_CHARS)) {
					break;
				}
				List<SegmentResponse> batch = new ArrayList<>();
				int size = 0;
				for (SegmentResponse segment : pending) {
					batch.add(segment);
					size += segment.text().length();
					if (size >= BATCH_CHARS) {
						break;
					}
				}

				Cancel cancel = new Cancel();
				synchronized (e) {
					e.text = cursor.minutes();
					e.cancel = cancel;
				}
				announced = true;
				emit(id, e);
				String text = refine(id, cursor.minutes(), batch, e, cancel);
				if (!text.isEmpty()) {
					save(id, text, batch.get(batch.size() - 1).id());
					synchronized (e) {
						e.text = text;
					}
					hub.publish(MeetingController.CHANGED, Map.of("id", id));
				}
				if (!isFinal || text.isEmpty()) {
					break;
				}
			}
		} catch (AiCancelledException ex) {
			// 다시 만들기로 멈췄다.
		} catch (RuntimeException ex) {
			log.error("회의록 작성 실패 (회의 {}): {}", id, ex.getMessage());
			announced = true;
			synchronized (e) {
				e.error = String.valueOf(ex.getMessage());
			}
		}
		return announced;
	}

	private String refine(Integer id, String previous, List<SegmentResponse> batch, Entry e, Cancel cancel) {
		MeetingResponse meeting = reader.find(id).orElse(null);
		if (meeting == null) {
			return "";
		}
		String info = Stream.of("제목: " + meeting.title(), "일시: " + localDateTime(meeting.startedAt()),
				meeting.place().isEmpty() ? null : "장소: " + meeting.place(),
				meeting.location().isEmpty() ? null : "위치: " + meeting.location(),
				meeting.attendees().isEmpty() ? null : "참석자: " + String.join(", ", meeting.attendees()))
				.filter(line -> line != null).collect(Collectors.joining("\n"));
		String lines = batch.stream().map(segment -> line(meeting, segment)).collect(Collectors.joining("\n"));
		String user = """
				[회의 정보]
				%s

				[지금까지의 회의록]
				%s

				[새로 추가된 발언 기록]
				%s

				지금까지의 회의록에 새 발언 내용을 반영해 회의록 전체를 다시 작성하세요. 기존 내용 중 여전히 유효한 것은 유지하세요."""
				.formatted(info, previous.isBlank() ? "(아직 없음)" : previous.strip(), lines);

		long[] lastEmit = { 0 };
		String text = ai.generate(new GenerateRequest(SYSTEM_PROMPT, user, full -> {
			long now = System.currentTimeMillis();
			if (now - lastEmit[0] < EMIT_MS) {
				return;
			}
			lastEmit[0] = now;
			synchronized (e) {
				e.text = full;
			}
			emit(id, e);
		}, cancel));
		if (text == null) {
			return "";
		}
		String known = Stream
				.of(meeting.attendees().stream(), meeting.speakerNames().values().stream(),
						reader.segments(id).stream().map(SegmentResponse::text))
				.flatMap(names -> names).collect(Collectors.joining("\n"));
		return MinutesText.removeInventedAssignees(MinutesText.stripFences(text), known);
	}

	/** 발언 한 줄: [시각] 발언자: 발언. 발언자를 구분해 두었으면 누가 한 말인지 함께 적는다. */
	static String line(MeetingResponse meeting, SegmentResponse segment) {
		String who = segment.speaker() == null ? ""
				: meeting.speakerNames().getOrDefault(segment.speaker(), "화자 " + segment.speaker()) + ": ";
		return "[" + MinutesText.formatClock(segment.startMs()) + "] " + who + segment.text();
	}

	static String localDateTime(Instant instant) {
		return DATE_TIME.format(instant.atZone(ZoneId.systemDefault()));
	}

	private Cursor cursor(Integer id) {
		return jdbc.query("select minutes, minutes_segment_id from meetings where id = ?",
				(row, index) -> new Cursor(row.getString("minutes"), row.getInt("minutes_segment_id")), id).stream()
				.findFirst().orElse(null);
	}

	private void save(Integer id, String minutes, int segmentId) {
		jdbc.update("update meetings set minutes = ?, minutes_segment_id = ?, updated_at = now() where id = ?",
				minutes, segmentId, id);
	}

	/** 서버가 꺼질 때 쓰던 것을 멈춘다. */
	@PreDestroy
	void shutdown() {
		scheduler.shutdownNow();
		for (Entry e : entries.values()) {
			synchronized (e) {
				e.finalQueued = false;
				if (e.cancel != null) {
					e.cancel.cancel();
				}
			}
		}
	}
}
