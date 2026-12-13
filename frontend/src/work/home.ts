import { addDays, dayDiff, formatTime, rangeLabel, ymd } from '@/lib/dates'
import type { CalendarEvent, MeetingSummary, Task } from '@/shared/types'

// 홈 화면에 보여 줄 것을 고르는 규칙. 기존 앱의 HomeView.tsx에서 옮겼다.

export type HomeKind = 'event' | 'meeting' | 'task'

/** 하루 칸에 보여 줄 최대 줄 수. 넘치면 "+n개 더"로 줄인다. */
export const WEEK_ROWS = 5

export interface AgendaItem {
  key: string
  kind: HomeKind
  id: number
  /** 앞에 적는 시각이나 기간 */
  time: string
  sort: string
  title: string
  sub: string
  isDone?: boolean
}

export interface WeekItem {
  key: string
  kind: HomeKind
  id: number
  time: string
  sort: string
  title: string
  isDone?: boolean
  isOverdue?: boolean
}

export interface WeekDay {
  day: string
  date: Date
  items: WeekItem[]
  /** 오늘과의 차이: 0 오늘, 1 내일, -1 어제 */
  diff: number
}

/** 일정이 걸친 날짜 범위 */
const eventSpan = (event: CalendarEvent): [string, string] => {
  const from = ymd(new Date(event.startsAt))
  return [from, event.endsAt ? ymd(new Date(event.endsAt)) : from]
}

/** 할 일이 걸친 날짜 범위. 기간이 없으면 null */
const taskSpan = (task: Task): [string, string] | null => {
  const from = task.startDate ?? task.dueDate
  const to = task.dueDate ?? task.startDate
  return from && to ? [from, to] : null
}

/** 그 날짜에 걸친 일정, 그날 열린 회의, 그날에 걸친 할 일을 시간순으로 */
export function agendaOf(events: CalendarEvent[], meetings: MeetingSummary[], tasks: Task[], day: string): AgendaItem[] {
  const items: AgendaItem[] = []
  for (const event of events) {
    const [from, to] = eventSpan(event)
    if (from > day || to < day) continue
    const isMulti = to > from
    items.push({
      key: `e${event.id}`,
      kind: 'event',
      id: event.id,
      time: event.allDay || isMulti ? (isMulti ? rangeLabel(from, to) : '종일') : formatTime(event.startsAt),
      sort: event.allDay || isMulti ? '0' : event.startsAt,
      title: event.title,
      sub: event.location
    })
  }
  for (const meeting of meetings) {
    if (ymd(new Date(meeting.startedAt)) !== day) continue
    items.push({
      key: `m${meeting.id}`,
      kind: 'meeting',
      id: meeting.id,
      time: formatTime(meeting.startedAt),
      sort: meeting.startedAt,
      title: meeting.title,
      sub: meeting.place
    })
  }
  for (const task of tasks) {
    const span = taskSpan(task)
    if (!span || span[0] > day || span[1] < day) continue
    const [from, to] = span
    const isDone = task.status === 'done'
    const isTimed = !!task.startTime && from === to
    items.push({
      key: `t${task.id}`,
      kind: 'task',
      id: task.id,
      time: isTimed
        ? `${task.startTime}${task.endTime ? `~${task.endTime}` : ''}`
        : from === to
          ? '할 일'
          : rangeLabel(from, to),
      // 시각이 있는 할 일은 일정과 함께 시간순으로, 없는 것은 일정 뒤에 둔다. 끝낸 일은 맨 아래.
      sort: isTimed ? new Date(`${day}T${task.startTime}`).toISOString() : `z${isDone ? 1 : 0}`,
      title: task.title,
      sub: task.assignee,
      isDone
    })
  }
  return items.sort((a, b) => a.sort.localeCompare(b.sort))
}

/** 가운데 날짜의 앞뒤 사흘씩 7일: 날짜마다 그날의 일정, 회의, 할 일을 시간순으로 모은다. */
export function weekOf(
  events: CalendarEvent[],
  meetings: MeetingSummary[],
  tasks: Task[],
  now: string,
  shift: number
): WeekDay[] {
  return Array.from({ length: 7 }, (_, i) => {
    const day = addDays(now, i - 3 + shift)
    const items: WeekItem[] = []
    for (const event of events) {
      const [from, to] = eventSpan(event)
      if (day < from || day > to) continue
      const isTimed = !event.allDay && from === to
      const time = isTimed ? formatTime(event.startsAt) : ''
      items.push({ key: `e${event.id}`, kind: 'event', id: event.id, time, sort: isTimed ? `1${time}` : '0', title: event.title })
    }
    for (const meeting of meetings) {
      if (ymd(new Date(meeting.startedAt)) !== day) continue
      const time = formatTime(meeting.startedAt)
      items.push({ key: `m${meeting.id}`, kind: 'meeting', id: meeting.id, time, sort: `1${time}`, title: meeting.title })
    }
    for (const task of tasks) {
      const span = taskSpan(task)
      if (!span || day < span[0] || day > span[1]) continue
      const isDone = task.status === 'done'
      const isTimed = !!task.startTime && span[0] === span[1]
      items.push({
        key: `t${task.id}`,
        kind: 'task',
        id: task.id,
        time: isTimed ? (task.startTime ?? '') : '',
        // 시각이 있는 할 일은 일정과 함께 시간순으로, 없는 것은 맨 아래에 둔다.
        sort: isTimed ? `1${task.startTime}` : `2${isDone ? 1 : 0}`,
        title: task.title,
        isDone,
        isOverdue: !isDone && !!task.dueDate && task.dueDate < now
      })
    }
    items.sort((a, b) => a.sort.localeCompare(b.sort))
    return { day, date: new Date(`${day}T00:00`), items, diff: dayDiff(now, day) }
  })
}

export interface HomeTasks {
  /** 오늘이 기한인 일 */
  dueToday: Task[]
  /** 사흘 안에 기한이 오는 일 */
  soon: Task[]
  /** 밀린 일정: 기한이 지났는데 끝내지 못한 일. 오래 밀린 것부터 */
  late: Task[]
  doing: Task[]
  /** 기간(시작일·기한)을 정하지 않은 일. 직접 정한 순서대로 */
  noDate: Task[]
  /** 이번 주(일요일부터)에 끝낸 일 */
  doneThisWeek: Task[]
}

/** 할 일을 홈 화면의 묶음으로 나눈다. */
export function homeTasks(tasks: Task[], now: string): HomeTasks {
  const open = tasks.filter((task) => task.status !== 'done')
  const weekStart = addDays(now, -new Date(`${now}T00:00`).getDay())
  return {
    dueToday: open.filter((task) => task.dueDate === now),
    soon: open.filter((task) => task.dueDate && task.dueDate > now && task.dueDate <= addDays(now, 3)),
    late: open
      .filter((task) => task.dueDate && task.dueDate < now)
      .sort((a, b) => (a.dueDate ?? '').localeCompare(b.dueDate ?? '') || a.position - b.position),
    doing: open.filter((task) => task.status === 'doing'),
    noDate: open.filter((task) => !task.dueDate && !task.startDate).sort((a, b) => a.position - b.position || a.id - b.id),
    doneThisWeek: tasks.filter(
      (task) => task.status === 'done' && task.completedAt && ymd(new Date(task.completedAt)) >= weekStart
    )
  }
}

/** 일주일 달력의 날짜 이름: 오늘, 내일, 어제, 그 밖에는 요일 */
export function dayName(diff: number, date: Date): string {
  if (diff === 0) return '오늘'
  if (diff === 1) return '내일'
  if (diff === -1) return '어제'
  return '일월화수목금토'[date.getDay()]
}
