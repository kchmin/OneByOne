package io.github.kchmin.onebyone.alert;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.common.NotFoundException;

/**
 * 할 일 알림. 기존 앱의 reminders.ts를 대신한다.
 * 할 일에 알림 시각을 적어 두면 그 시각에 알림이 뜨고, 확인을 눌러 닫아도 완료할 때까지 30분마다 다시 뜬다.
 * 떠 있는 알림은 서버가 기억한다. 화면을 닫아 둔 동안 된 알림은 다음에 화면을 열 때 보인다.
 * 서버를 다시 시작하면 떠 있던 알림은 잊히고, 끝내지 않은 일은 30분 뒤에 다시 알린다.
 */
@Service
public class AlertService {

	/** 완료할 때까지 다시 알리는 간격(분) */
	static final int REPEAT_MINUTES = 30;

	private final AlertRepository repository;
	/** 지금 화면에 떠 있는 알림들 (확인을 누를 때까지 남는다) */
	private final List<TaskAlert> active = new ArrayList<>();

	public AlertService(AlertRepository repository) {
		this.repository = repository;
	}

	public synchronized List<TaskAlert> list() {
		return List.copyOf(active);
	}

	/**
	 * 알림 시각이 된 할 일을 찾아 떠 있는 알림에 올린다.
	 *
	 * @return 새로 올린 것이 있으면 true
	 */
	public synchronized boolean check() {
		List<TaskAlert> fresh = repository.claimDue(REPEAT_MINUTES);
		if (fresh.isEmpty()) {
			return false;
		}
		Set<Integer> ids = fresh.stream().map(TaskAlert::id).collect(Collectors.toSet());
		active.removeIf(alert -> ids.contains(alert.id()));
		active.addAll(fresh);
		active.sort(Comparator.comparing(TaskAlert::remindAt));
		return true;
	}

	/** 확인: 알림 하나를 닫는다. */
	public synchronized void dismiss(Integer id) {
		active.removeIf(alert -> alert.id().equals(id));
	}

	/** 모두 확인 */
	public synchronized void dismissAll() {
		active.clear();
	}

	/** 몇 분 뒤에 다시 알린다. */
	public synchronized void snooze(Integer id, int minutes) {
		if (repository.snooze(id, Math.max(1, minutes)) == 0) {
			throw new NotFoundException("할 일", id);
		}
		dismiss(id);
	}

	/** 알림에서 바로 완료 처리한다. */
	public synchronized void complete(Integer id) {
		if (repository.complete(id) == 0) {
			throw new NotFoundException("할 일", id);
		}
		dismiss(id);
	}
}
