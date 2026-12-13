import { addDays, daysBetween, ymd } from '@/lib/dates'
import type { CalendarEvent, MeetingSummary, Task } from '@/shared/types'

// 달력에 일정, 회의, 할 일을 놓는 규칙. 기존 앱의 CalendarView.tsx에서 옮겼다.

interface ItemBase {
  key: string
  sort: string
  /** 기간의 첫날인지 */
  first: boolean
  /** 기간의 마지막 날인지 */
  last: boolean
  /** 여러 날에 걸친 항목인지 */
  multi: boolean
  /**
   * 제목을 쓰는 칸(기간 첫날 또는 그 주의 첫 칸)에만 들어가는 값.
   * 이 칸부터 그 주 안에서 며칠 동안 이어지는지, 그리고 그 주 안에서 기간이 끝나는지.
   */
  label?: { days: number; ends: boolean }
}

export type CalItem =
  | (ItemBase & { kind: 'event'; event: CalendarEvent })
  | (ItemBase & { kind: 'meeting'; meeting: MeetingSummary })
  | (ItemBase & { kind: 'task'; task: Task })

/** 달력 한 칸: 기간 막대가 놓이는 줄(lanes)과 하루짜리 항목(singles) */
export interface CalCell {
  /** 같은 기간 항목은 한 주 안에서 늘 같은 줄에 놓여 옆 칸과 이어진다. 빈 줄은 null */
  lanes: (CalItem | null)[]
  singles: CalItem[]
}

/** 한 칸에 보여 주는 항목 수. 넘치면 "+n개 더"로 접는다. */
export const MAX_ITEMS = 4

/** 그 달의 달력에 보이는 6주 (일요일부터) */
export function monthDays(month: Date): Date[] {
  const first = new Date(month.getFullYear(), month.getMonth(), 1)
  first.setDate(1 - first.getDay())
  return Array.from({ length: 42 }, (_, i) => new Date(first.getFullYear(), first.getMonth(), first.getDate() + i))
}

/** 일정, 회의, 할 일을 날짜별로 한데 모은다. 기간이 있는 것은 시작일부터 종료일까지 모든 날짜에 넣는다. */
export function itemsByDay(events: CalendarEvent[], meetings: MeetingSummary[], tasks: Task[]): Map<string, CalItem[]> {
  const map = new Map<string, CalItem[]>()
  const put = (day: string, item: CalItem): void => {
    const list = map.get(day)
    if (list) list.push(item)
    else map.set(day, [item])
  }
  for (const event of events) {
    const from = ymd(new Date(event.startsAt))
    const to = event.endsAt ? ymd(new Date(event.endsAt)) : from
    const span = daysBetween(from, to)
    for (const day of span) {
      put(day, {
        kind: 'event',
        key: `e${event.id}`,
        sort: event.allDay || span.length > 1 ? '0' : `1${event.startsAt}`,
        first: day === from,
        last: day === to,
        multi: span.length > 1,
        event
      })
    }
  }
  for (const meeting of meetings) {
    put(ymd(new Date(meeting.startedAt)), {
      kind: 'meeting',
      key: `m${meeting.id}`,
      sort: `1${meeting.startedAt}`,
      first: true,
      last: true,
      multi: false,
      meeting
    })
  }
  for (const task of tasks) {
    const from = task.startDate ?? task.dueDate
    const to = task.dueDate ?? task.startDate
    if (!from || !to) continue
    const span = daysBetween(from, to)
    for (const day of span) {
      put(day, {
        kind: 'task',
        key: `t${task.id}`,
        sort: `2${task.status === 'done' ? 1 : 0}`,
        first: day === from,
        last: day === to,
        multi: span.length > 1,
        task
      })
    }
  }
  for (const list of map.values()) list.sort((a, b) => a.sort.localeCompare(b.sort))
  return map
}

/**
 * 기간 항목을 주 단위로 줄에 배치해, 시작일부터 종료일까지 한 줄로 이어지게 한다.
 *
 * @param days 달력에 보이는 날짜들 (7의 배수, YYYY-MM-DD)
 */
export function layoutCells(days: string[], byDay: Map<string, CalItem[]>): Map<string, CalCell> {
  const map = new Map<string, CalCell>()
  const cell = (day: string): CalCell => {
    let c = map.get(day)
    if (!c) map.set(day, (c = { lanes: [], singles: [] }))
    return c
  }
  for (let w = 0; w < days.length; w += 7) {
    const week = days.slice(w, w + 7)
    const spans = new Map<string, { days: string[]; items: CalItem[] }>()
    for (const day of week) {
      for (const item of byDay.get(day) ?? []) {
        if (!item.multi) {
          cell(day).singles.push(item)
          continue
        }
        const span = spans.get(item.key) ?? { days: [], items: [] }
        span.days.push(day)
        span.items.push(item)
        spans.set(item.key, span)
      }
    }
    // 먼저 시작하는 것, 같으면 긴 것부터 위쪽 줄을 차지한다.
    const ordered = [...spans.values()].sort((a, b) => a.days[0].localeCompare(b.days[0]) || b.days.length - a.days.length)
    const taken: Set<string>[] = []
    for (const span of ordered) {
      let lane = 0
      while (taken[lane] && span.days.some((d) => taken[lane].has(d))) lane++
      taken[lane] ??= new Set()
      span.days.forEach((day, i) => {
        taken[lane].add(day)
        const c = cell(day)
        while (c.lanes.length <= lane) c.lanes.push(null)
        // 제목은 그 주에서 막대가 시작되는 칸에 한 번만 쓰고, 이어지는 칸 폭을 모두 쓴다.
        c.lanes[lane] =
          i === 0
            ? { ...span.items[i], label: { days: span.days.length, ends: span.items[span.items.length - 1].last } }
            : span.items[i]
      })
    }
  }
  return map
}

/** 시각을 n일 옮긴다. 시와 분은 그대로다. */
export function shiftDays(iso: string, delta: number): string {
  const d = new Date(iso)
  d.setDate(d.getDate() + delta)
  return d.toISOString()
}

/** 할 일의 기간 전체를 n일 옮긴 값 */
export function shiftTask(task: Task, delta: number): { startDate: string | null; dueDate: string | null } {
  return {
    startDate: task.startDate ? addDays(task.startDate, delta) : null,
    dueDate: task.dueDate ? addDays(task.dueDate, delta) : null
  }
}
