package io.github.kchmin.onebyone.task;

/** 하위 할 일 한 줄. `tasks.checklist`(jsonb)에 배열로 들어 있다. */
public record ChecklistItem(String text, boolean done) {
}
