package io.github.kchmin.onebyone.alert;

import java.time.Instant;
import java.time.LocalDate;

/** 알림 시각이 되어 화면에 떠 있는 할 일. 기존 앱의 TaskAlert와 같은 모양이다. startTime은 HH:MM */
public record TaskAlert(Integer id, String title, Instant remindAt, LocalDate dueDate, String startTime, int priority) {
}
