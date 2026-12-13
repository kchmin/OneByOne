package io.github.kchmin.onebyone.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github.kchmin.onebyone.realtime.EventHub;

/**
 * 알림 시각이 됐는지 주기적으로 확인한다.
 * 확인할 때 할 일에 "알렸다"고 적으므로(DB를 바꾼다), 테스트에서는 onebyone.remind.enabled=false로 끈다.
 */
@Component
@ConditionalOnProperty(name = "onebyone.remind.enabled", havingValue = "true", matchIfMissing = true)
public class AlertScheduler {

	private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

	private final AlertService service;
	private final EventHub hub;

	public AlertScheduler(AlertService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@Scheduled(fixedDelayString = "${onebyone.remind.tick-ms:15000}")
	public void tick() {
		try {
			if (service.check()) {
				hub.publish(AlertController.ALERTS, service.list());
			}
		} catch (DataAccessException ex) {
			log.warn("알림 확인 실패: {}", ex.getMostSpecificCause().getMessage());
		}
	}
}
