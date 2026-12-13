package io.github.kchmin.onebyone.meeting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.realtime.EventHub;
import io.github.kchmin.onebyone.settings.AppSettings;
import io.github.kchmin.onebyone.settings.SettingsStore;

/** 회의록이 완성된 뒤 이어서 하는 일. 기존 앱의 followup.ts를 옮겼다. */
@Service
public class FollowupService {

	/** 화면에 한 줄로 알린다. (기존 앱의 onNotice) */
	public static final String NOTICE_EVENT = "notice";
	private static final String TASKS_CHANGED = "tasksChanged";

	private static final Logger log = LoggerFactory.getLogger(FollowupService.class);

	private final SettingsStore settings;
	private final MeetingReader reader;
	private final MeetingTaskService meetingTasks;
	private final EventHub hub;
	private final DiarizeService diarizer;
	private final MailService mail;

	public FollowupService(SettingsStore settings, MeetingReader reader, MeetingTaskService meetingTasks,
			EventHub hub, DiarizeService diarizer, MailService mail) {
		this.diarizer = diarizer;
		this.mail = mail;
		this.settings = settings;
		this.reader = reader;
		this.meetingTasks = meetingTasks;
		this.hub = hub;
	}

	/**
	 * 회의록이 완성된 뒤 이어서 하는 일: 할 일 등록 → 결과 메일 초안 → 발언자 구분.
	 * 설정("회의가 끝나면 자동으로")에서 끈 것은 건너뛴다. 하나가 실패해도 나머지는 계속한다.
	 */
	public void afterMeeting(Integer meetingId) {
		AppSettings.After after = settings.get().after();
		MeetingResponse meeting = reader.find(meetingId).orElse(null);
		if (meeting == null) {
			return;
		}
		List<String> done = new ArrayList<>();

		if (after.tasks() && !meeting.minutes().isBlank()) {
			try {
				int added = meetingTasks.importTasks(meetingId);
				if (added > 0) {
					done.add("할 일 " + added + "건 등록");
					hub.publish(TASKS_CHANGED, Map.of());
				}
			} catch (RuntimeException ex) {
				log.error("할 일 자동 등록 실패 (회의 {}): {}", meetingId, ex.getMessage());
			}
		}

		if (after.mail() && !meeting.minutes().isBlank()) {
			mail.write(meetingId);
			if (mail.state(meetingId).map(MeetingJobState::error).isEmpty()) {
				done.add("결과 메일 초안 작성");
			}
		}

		if (after.speakers() && meeting.hasAudio() && !meeting.segments().isEmpty() && diarizer.available()) {
			// 끝날 때까지 기다린다. 실패하면 이유가 상태에 남는다.
			diarizer.enqueue(meetingId, null).join();
			if (diarizer.state(meetingId).map(MeetingJobState::error).isEmpty()) {
				done.add("발언자 구분");
			}
		}

		if (!done.isEmpty()) {
			hub.publish(NOTICE_EVENT,
					Map.of("message", "\"" + meeting.title() + "\" 회의 정리를 마쳤습니다: " + String.join(", ", done)));
		}
	}
}
