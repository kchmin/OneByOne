import { ymd } from '@/lib/dates'
import type { CalendarEvent, MeetingSummary, Task } from '@/shared/types'

// 주간·일간 보기에 일정, 회의, 할 일을 놓는 규칙. 기존 앱의 WeekView.tsx에서 옮겼다.

/** 한 시간의 높이(px) */
export const HOUR = 48
/** 끌어서 옮기거나 늘일 때 맞춰지는 단위(분) */
export const SNAP = 15
const DAY_MINUTES = 24 * 60

/** 위쪽 "종일·할 일" 줄에 놓이는 항목 */
export type AllDayItem =
  | { key: string; kind: 'event'; title: string; event: CalendarEvent }
  | { key: string; kind: 'task'; title: string; task: Task; isDone: boolean; isOverdue: boolean }

/** 시간대에 놓이는 항목 */
export interface Block {
  key: string
  kind: 'event' | 'meeting' | 'task'
  title: string
  sub: string
  /** 자정부터의 분 */
  start: number
  end: number
  /** 시간이 겹칠 때 옆으로 몇 번째 칸인지 */
  col: number
  /** 끌어서 옮기거나 늘일 수 있는 일정 */
  event?: CalendarEvent
  /** 시각이 정해진 할 일. 일정처럼 끌어서 옮기거나 늘일 수 있다. */
  task?: Task
  meeting?: MeetingSummary
  isDone?: boolean
}

export interface WeekColumn {
  date: Date
  day: string
  allDay: AllDayItem[]
  blocks: Block[]
  /** 이 날짜에서 옆으로 나란히 놓이는 칸 수 */
  cols: number
}

const minutesOf = (iso: string): number => {
  const d = new Date(iso)
  return d.getHours() * 60 + d.getMinutes()
}

export const toMinutes = (time: string): number => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5))

export const clockLabel = (minutes: number): string =>
  `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`

/** 시각의 한 시간 뒤 (자정을 넘기지 않게) */
export function hourAfter(time: string): string {
  const hour = Number(time.slice(0, 2))
  return hour >= 23 ? '23:59' : `${String(hour + 1).padStart(2, '0')}${time.slice(2)}`
}

/** 시작 날짜부터 n일 */
export function weekDays(start: Date, count: number): Date[] {
  return Array.from({ length: count }, (_, i) => new Date(start.getFullYear(), start.getMonth(), start.getDate() + i))
}

/**
 * 날짜별로 시간대에 놓을 것과 위쪽 줄에 놓을 것을 나눈다.
 * 종일 일정, 여러 날 일정, 시각이 없거나 여러 날인 할 일은 위쪽 줄에 간다.
 */
export function weekColumns(
  days: Date[],
  events: CalendarEvent[],
  meetings: MeetingSummary[],
  tasks: Task[],
  now: string
): WeekColumn[] {
  return days.map((date) => {
    const day = ymd(date)
    const allDay: AllDayItem[] = []
    const blocks: Block[] = []
    for (const event of events) {
      const from = ymd(new Date(event.startsAt))
      const to = event.endsAt ? ymd(new Date(event.endsAt)) : from
      if (day < from || day > to) continue
      if (event.allDay || to > from) {
        allDay.push({ key: `e${event.id}`, kind: 'event', title: event.title, event })
        continue
      }
      const start = minutesOf(event.startsAt)
      // 끝나는 시각이 없으면 한 시간으로 그린다.
      const end = event.endsAt ? Math.max(start + SNAP, minutesOf(event.endsAt)) : start + 60
      blocks.push({ key: `e${event.id}`, kind: 'event', title: event.title, sub: event.location, start, end, col: 0, event })
    }
    for (const meeting of meetings) {
      if (ymd(new Date(meeting.startedAt)) !== day) continue
      const start = minutesOf(meeting.startedAt)
      const sameDayEnd = meeting.endedAt && ymd(new Date(meeting.endedAt)) === day ? minutesOf(meeting.endedAt) : start + 60
      blocks.push({
        key: `m${meeting.id}`,
        kind: 'meeting',
        title: meeting.title,
        sub: meeting.place,
        start,
        end: Math.max(start + 20, sameDayEnd),
        col: 0,
        meeting
      })
    }
    for (const task of tasks) {
      const from = task.startDate ?? task.dueDate
      const to = task.dueDate ?? task.startDate
      if (!from || !to || day < from || day > to) continue
      const isDone = task.status === 'done'
      // 시각을 정한 하루짜리 할 일은 그 시간대에 놓는다.
      if (task.startTime && from === to) {
        const start = toMinutes(task.startTime)
        const end = task.endTime ? Math.max(start + SNAP, toMinutes(task.endTime)) : start + 60
        blocks.push({ key: `t${task.id}`, kind: 'task', title: task.title, sub: task.assignee, start, end, col: 0, task, isDone })
        continue
      }
      allDay.push({
        key: `t${task.id}`,
        kind: 'task',
        title: task.title,
        task,
        isDone,
        isOverdue: !isDone && !!task.dueDate && task.dueDate < now
      })
    }
    // 시간이 겹치는 것은 옆으로 나란히 놓는다.
    blocks.sort((a, b) => a.start - b.start || b.end - a.end)
    const ends: number[] = []
    for (const block of blocks) {
      let col = ends.findIndex((end) => end <= block.start)
      if (col < 0) col = ends.length
      ends[col] = block.end
      block.col = col
    }
    return { date, day, allDay, blocks, cols: Math.max(1, ends.length) }
  })
}

/** 끌고 있는 항목이 지금 놓일 시각. 옮길 때는 길이를 유지하고, 늘일 때는 시작을 그대로 둔다. */
export function dragPreview(
  mode: 'move' | 'resize',
  start: number,
  end: number,
  deltaMin: number
): { start: number; end: number } {
  if (mode === 'resize') return { start, end: Math.max(start + SNAP, Math.min(DAY_MINUTES, end + deltaMin)) }
  const length = end - start
  const from = Math.max(0, Math.min(DAY_MINUTES - length, start + deltaMin))
  return { start: from, end: from + length }
}

/** 시간표에서 누른 높이(px)를 30분 단위 시각으로 바꾼다. */
export function timeAtOffset(y: number): string {
  const half = Math.max(0, Math.min(47, Math.floor(y / (HOUR / 2))))
  return clockLabel(half * 30)
}
