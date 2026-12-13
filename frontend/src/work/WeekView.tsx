import { Square, SquareCheck } from "lucide-react";
import {
  useEffect,
  useMemo,
  useRef,
  useState,
  type CSSProperties,
  type PointerEvent,
} from "react";
import { ymd } from "@/lib/dates";
import { cn } from "@/lib/utils";
import type { CalendarEvent, MeetingSummary, Task } from "@/shared/types";
import {
  clockLabel,
  dragPreview,
  HOUR,
  SNAP,
  timeAtOffset,
  weekColumns,
  weekDays,
  type Block,
} from "./week";

type Props = {
  /** 보여 줄 것만 넘긴다 (종류별로 숨기는 것은 부르는 쪽에서 한다). */
  events: CalendarEvent[];
  tasks: Task[];
  meetings: MeetingSummary[];
  /** 첫 날짜: 주간 보기는 그 주의 일요일, 일간 보기는 그날 */
  start: Date;
  /** 보여 줄 날짜 수: 주간 7, 일간 1 */
  count: number;
  now: string;
  /** 빈 시간대를 누르면 그 날짜·시각으로 새 일정을 만든다. */
  onNew: (day: string, time: string) => void;
  onEditEvent: (event: CalendarEvent) => void;
  onEditTask: (task: Task) => void;
  onOpenMeeting: (meetingId: number) => void;
  /** 일정을 끌어서 옮기거나 아래 끝을 끌어 늘였을 때. endsAt이 null이면 끝나는 시각 없음 */
  onChangeEvent: (
    event: CalendarEvent,
    startsAt: string,
    endsAt: string | null,
  ) => void;
  /** 위쪽 줄의 종일 일정·할 일을 다른 날짜로 끌어다 놓았을 때. data는 "e12@2026-12-06" 형식 */
  onDropDay: (day: string, data: string) => void;
  /** 시각이 있는 할 일을 끌어서 옮기거나 늘였을 때. endTime이 null이면 끝 시각 없음 */
  onChangeTask: (
    task: Task,
    day: string,
    startTime: string,
    endTime: string | null,
  ) => void;
  /** 위쪽 줄의 종일 일정·할 일을 시간대에 끌어다 놓아 시각을 정했을 때 */
  onDropTime: (day: string, time: string, data: string) => void;
};

type Drag = {
  key: string;
  mode: "move" | "resize";
  block: Block;
  /** 잡은 순간의 포인터 위치 */
  x: number;
  y: number;
  dayIndex: number;
  /** 한 날짜 칸의 폭 */
  colWidth: number;
  /** 지금 끌고 있는 만큼: 분, 날짜 수 */
  deltaMin: number;
  deltaDay: number;
  isMoved: boolean;
};

const WEEKDAYS = "일월화수목금토";
const DAY_MINUTES = 24 * 60;

/** 주간·일간 보기: 날짜별로 시간대에 일정과 회의를 놓고, 종일 일정과 할 일은 위쪽 줄에 모은다. */
export function WeekView({
  events,
  tasks,
  meetings,
  start,
  count,
  now,
  onNew,
  onEditEvent,
  onEditTask,
  onOpenMeeting,
  onChangeEvent,
  onDropDay,
  onChangeTask,
  onDropTime,
}: Props) {
  const scroller = useRef<HTMLDivElement>(null);
  const [clock, setClock] = useState(() => new Date());
  const [drag, setDrag] = useState<Drag | null>(null);
  const [dropDay, setDropDay] = useState<string | null>(null);
  /** 끌기가 끝난 직후의 클릭으로 편집 창이나 새 일정 창이 열리지 않게 한다. */
  const justDragged = useRef(false);
  /** 빈 시간대에서 누르기 시작했는지. 항목을 잡고 끌다가 빈 곳에 놓았을 때 새 일정 창이 뜨지 않게 한다. */
  const pressedEmpty = useRef(false);
  const days = useMemo(() => weekDays(start, count), [start, count]);
  const columns = useMemo(
    () => weekColumns(days, events, meetings, tasks, now),
    [days, events, meetings, tasks, now],
  );

  // 처음 열면 업무 시작 시간쯤이 보이게 한다.
  useEffect(() => {
    if (scroller.current) scroller.current.scrollTop = HOUR * 7.5;
  }, []);
  useEffect(() => {
    const timer = setInterval(() => setClock(new Date()), 60_000);
    return () => clearInterval(timer);
  }, []);

  const handleOpen = (block: Block) => {
    if (block.event) onEditEvent(block.event);
    else if (block.task) onEditTask(block.task);
    else if (block.meeting) onOpenMeeting(block.meeting.id);
  };

  const handleDragStart = (
    e: PointerEvent<HTMLElement>,
    block: Block,
    dayIndex: number,
    mode: Drag["mode"],
  ) => {
    if ((!block.event && !block.task) || e.button !== 0) return;
    e.stopPropagation();
    const column = e.currentTarget
      .closest(".week-col")
      ?.getBoundingClientRect();
    e.currentTarget.setPointerCapture(e.pointerId);
    setDrag({
      key: block.key,
      mode,
      block,
      x: e.clientX,
      y: e.clientY,
      dayIndex,
      colWidth: column?.width ?? 0,
      deltaMin: 0,
      deltaDay: 0,
      isMoved: false,
    });
  };

  const handleDragMove = (e: PointerEvent<HTMLElement>) => {
    if (!drag) return;
    const deltaMin =
      Math.round((((e.clientY - drag.y) / HOUR) * 60) / SNAP) * SNAP;
    const rawDay =
      drag.mode === "move" && drag.colWidth > 0
        ? Math.round((e.clientX - drag.x) / drag.colWidth)
        : 0;
    const deltaDay = Math.max(
      -drag.dayIndex,
      Math.min(count - 1 - drag.dayIndex, rawDay),
    );
    const isMoved =
      drag.isMoved ||
      Math.abs(e.clientY - drag.y) > 4 ||
      Math.abs(e.clientX - drag.x) > 4;
    if (
      deltaMin !== drag.deltaMin ||
      deltaDay !== drag.deltaDay ||
      isMoved !== drag.isMoved
    ) {
      setDrag({ ...drag, deltaMin, deltaDay, isMoved });
    }
  };

  const handleDragEnd = (isCommitted: boolean) => {
    const d = drag;
    if (!d) return;
    setDrag(null);
    if (!d.isMoved) return;
    justDragged.current = true;
    setTimeout(() => (justDragged.current = false), 0);
    const next = dragPreview(d.mode, d.block.start, d.block.end, d.deltaMin);
    if (
      !isCommitted ||
      (next.start === d.block.start &&
        next.end === d.block.end &&
        d.deltaDay === 0)
    )
      return;
    const target = days[d.dayIndex + d.deltaDay];
    const at = (minutes: number) =>
      new Date(
        target.getFullYear(),
        target.getMonth(),
        target.getDate(),
        0,
        minutes,
      ).toISOString();
    const last = Math.min(next.end, DAY_MINUTES - 1);
    // 끝나는 시각이 없던 것은 옮기기만 하면 그대로 없이 두고, 늘였을 때만 끝나는 시각을 준다.
    if (d.block.task) {
      const endTime =
        d.mode === "move" && !d.block.task.endTime ? null : clockLabel(last);
      onChangeTask(d.block.task, ymd(target), clockLabel(next.start), endTime);
    } else if (d.block.event) {
      onChangeEvent(
        d.block.event,
        at(next.start),
        d.mode === "move" && !d.block.event.endsAt ? null : at(last),
      );
    }
  };

  const nowTop = ((clock.getHours() * 60 + clock.getMinutes()) / 60) * HOUR;

  return (
    <div
      className={cn(
        "week",
        count === 1 && "week-single",
        drag?.isMoved && "week-dragging",
      )}
      style={{ "--week-cols": count } as CSSProperties}
    >
      <div className="week-scroll" ref={scroller}>
        {/* 머리줄을 스크롤 영역 안에 붙여 두어, 스크롤 막대가 있어도 시간표와 세로선이 맞는다. */}
        <div className="week-top">
          <div className="week-head">
            <div className="week-corner" />
            {columns.map(({ date, day }) => (
              <div
                key={day}
                className={cn(
                  "week-dayname",
                  day === now && "today",
                  date.getDay() === 0 && "sun",
                  date.getDay() === 6 && "sat",
                )}
              >
                {WEEKDAYS[date.getDay()]} <b>{date.getDate()}</b>
              </div>
            ))}
          </div>
          <div className="week-allday">
            <div className="week-corner">종일·할 일</div>
            {columns.map(({ day, allDay }) => (
              <div
                key={day}
                className={cn(
                  "week-allday-cell",
                  day === now && "today",
                  dropDay === day && "drop",
                )}
                data-day={day}
                onDragOver={(e) => {
                  e.preventDefault();
                  if (dropDay !== day) setDropDay(day);
                }}
                onDragLeave={() => dropDay === day && setDropDay(null)}
                onDrop={(e) => {
                  e.preventDefault();
                  setDropDay(null);
                  onDropDay(day, e.dataTransfer.getData("text/plain"));
                }}
              >
                {allDay.map((item) => {
                  const Check =
                    item.kind === "task" && item.isDone ? SquareCheck : Square;
                  return (
                    <button
                      key={item.key}
                      type="button"
                      data-item={item.key}
                      className={cn(
                        "cal-item",
                        item.kind === "event" ? "cal-event" : "cal-task",
                        item.kind === "task" && item.isDone && "done",
                        item.kind === "task" && item.isOverdue && "overdue",
                      )}
                      title={`${item.title}\n다른 날짜로 끌어서 옮기거나, 아래 시간대에 끌어다 놓아 시각을 정할 수 있습니다`}
                      draggable
                      onDragStart={(e) =>
                        e.dataTransfer.setData(
                          "text/plain",
                          `${item.key}@${day}`,
                        )
                      }
                      onClick={() =>
                        item.kind === "event"
                          ? onEditEvent(item.event)
                          : onEditTask(item.task)
                      }
                    >
                      {item.kind === "task" && (
                        <Check
                          className="cal-check"
                          aria-label={item.isDone ? "완료" : "할 일"}
                        />
                      )}
                      {item.title}
                    </button>
                  );
                })}
              </div>
            ))}
          </div>
        </div>
        <div className="week-grid" style={{ height: HOUR * 24 }}>
          <div className="week-hours">
            {Array.from({ length: 24 }, (_, hour) => (
              <div
                key={hour}
                className="week-hour"
                style={{ top: hour * HOUR }}
              >
                {hour > 0 && `${String(hour).padStart(2, "0")}:00`}
              </div>
            ))}
          </div>
          {columns.map(({ day, blocks, cols }, dayIndex) => (
            <div
              key={day}
              className={cn("week-col", day === now && "today")}
              data-day={day}
              style={{ backgroundSize: `100% ${HOUR}px` }}
              onPointerDown={(e) => {
                pressedEmpty.current = e.target === e.currentTarget;
              }}
              // 위쪽 줄의 종일 일정·할 일을 시간대에 끌어다 놓으면 그 시각으로 정한다.
              onDragOver={(e) => e.preventDefault()}
              onDrop={(e) => {
                e.preventDefault();
                const y =
                  e.clientY - e.currentTarget.getBoundingClientRect().top;
                onDropTime(
                  day,
                  timeAtOffset(y),
                  e.dataTransfer.getData("text/plain"),
                );
              }}
              onClick={(e) => {
                if (justDragged.current || !pressedEmpty.current) return;
                onNew(
                  day,
                  timeAtOffset(
                    e.clientY - e.currentTarget.getBoundingClientRect().top,
                  ),
                );
              }}
            >
              {day === now && (
                <div className="week-now" style={{ top: nowTop }} />
              )}
              {blocks.map((block) => {
                const dragging =
                  drag?.key === block.key && drag.isMoved ? drag : null;
                const time = dragging
                  ? dragPreview(
                      dragging.mode,
                      block.start,
                      block.end,
                      dragging.deltaMin,
                    )
                  : block;
                const height = Math.max(
                  22,
                  ((time.end - time.start) / 60) * HOUR - 2,
                );
                // 끄는 동안에는 칸 전체 폭으로, 옮겨 갈 날짜 칸 위에 그린다.
                const style: CSSProperties = dragging
                  ? {
                      top: (time.start / 60) * HOUR,
                      height,
                      left: 0,
                      width: "calc(100% - 3px)",
                      transform: `translateX(${dragging.deltaDay * dragging.colWidth}px)`,
                    }
                  : {
                      top: (block.start / 60) * HOUR,
                      height,
                      left: `${(block.col / cols) * 100}%`,
                      width: `calc(${100 / cols}% - 3px)`,
                    };
                const isMovable = !!block.event || !!block.task;
                const Check = block.isDone ? SquareCheck : Square;
                return (
                  <button
                    key={block.key}
                    type="button"
                    data-item={block.key}
                    className={cn(
                      "week-block",
                      `cal-${block.kind}`,
                      block.isDone && "done",
                      time.end - time.start < 45 && "short",
                      isMovable && "movable",
                      dragging && "dragging",
                    )}
                    style={style}
                    title={`${block.title}${block.sub ? ` · ${block.sub}` : ""}${isMovable ? "\n끌어서 옮기고, 아래 끝을 끌어 시간을 늘이거나 줄일 수 있습니다" : ""}`}
                    onPointerDown={(e) =>
                      handleDragStart(e, block, dayIndex, "move")
                    }
                    onPointerMove={handleDragMove}
                    onPointerUp={() => handleDragEnd(true)}
                    onPointerCancel={() => handleDragEnd(false)}
                    onClick={(e) => {
                      e.stopPropagation();
                      if (justDragged.current) return;
                      handleOpen(block);
                    }}
                  >
                    <span className="week-block-time">
                      {clockLabel(time.start)}
                      {dragging && ` ~ ${clockLabel(time.end)}`}
                      {block.kind === "meeting" && " 회의"}
                    </span>
                    <span className="week-block-title">
                      {block.kind === "task" && (
                        <Check
                          className="cal-check"
                          aria-label={block.isDone ? "완료" : "할 일"}
                        />
                      )}
                      {block.title}
                    </span>
                    {block.sub && (
                      <span className="week-block-sub">{block.sub}</span>
                    )}
                    {isMovable && (
                      <span
                        className="week-resize"
                        onPointerDown={(e) =>
                          handleDragStart(e, block, dayIndex, "resize")
                        }
                        onPointerMove={handleDragMove}
                        onPointerUp={(e) => {
                          e.stopPropagation();
                          handleDragEnd(true);
                        }}
                        onPointerCancel={() => handleDragEnd(false)}
                        onClick={(e) => e.stopPropagation()}
                      />
                    )}
                  </button>
                );
              })}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
