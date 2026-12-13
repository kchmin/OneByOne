package io.github.kchmin.onebyone.meeting;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 서버가 녹음 도중에 꺼졌으면 그 회의가 "녹음 중"으로 남는다. 서버가 시작할 때 끝난 것으로 바꾼다. (기존 앱과 같다.)
 * DB를 바꾸는 일이라 테스트에서는 onebyone.recording.recover=false로 끈다.
 */
@Component
@ConditionalOnProperty(name = "onebyone.recording.recover", havingValue = "true", matchIfMissing = true)
public class RecordingRecovery {

	private static final Logger log = LoggerFactory.getLogger(RecordingRecovery.class);

	private final JdbcTemplate jdbc;

	public RecordingRecovery(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void recover() {
		try {
			int count = jdbc.update(
					"update meetings set status = 'done', ended_at = coalesce(ended_at, now()) where status = 'recording'");
			if (count > 0) {
				log.warn("녹음 도중에 끊긴 회의 {}건을 끝난 것으로 바꿨습니다.", count);
			}
		} catch (RuntimeException ex) {
			// DB에 연결하지 못해도 서버는 뜬다. 상태 화면이 알려 준다.
			log.warn("녹음 도중에 끊긴 회의를 확인하지 못했습니다: {}", ex.getMessage());
		}
	}
}
