import { addDays, shortDate, ymd } from '@/lib/dates'
import type { ScrumLog, Sprint, Task } from '@/shared/types'

// 데일리 스크럼의 계산. 기존 앱의 ScrumView.tsx(DailyScrum)와 HomeView.tsx에서 옮겼다.

export interface DailyDraft {
  yesterday: string
  today: string
  blockers: string
}

const lines = (tasks: Task[]): string => tasks.map((t) => `- ${t.title}`).join('\n')

/**
 * 할 일 데이터에서 그 날짜의 초안을 만든다.
 * - 어제 한 일: 직전 기록(없으면 전날)부터 그 날짜 전까지 끝낸 일
 * - 오늘 할 일: 진행 중인 일. 없으면 할 일 앞에서 3건. 종료하지 않은 스프린트를 보고 있으면 그 스프린트의 일만
 * - 막히는 점: 기한이 지난 일
 */
export function draftOf(tasks: Task[], logs: ScrumLog[], sprint: Sprint | null, date: string): DailyDraft {
  // logs는 최근 날짜부터 온다.
  const since = logs.find((log) => log.date < date)?.date ?? addDays(date, -1)
  const isInScope = (t: Task): boolean => !sprint || sprint.status === 'done' || t.sprintId === sprint.id
  const finished = tasks.filter((t) => {
    if (t.status !== 'done' || !t.completedAt) return false
    const day = ymd(new Date(t.completedAt))
    return day >= since && day < date
  })
  const doing = tasks.filter((t) => t.status === 'doing' && isInScope(t))
  const next = doing.length ? doing : tasks.filter((t) => t.status === 'todo' && isInScope(t)).slice(0, 3)
  const late = tasks.filter((t) => t.status !== 'done' && t.dueDate && t.dueDate < date)
  return {
    yesterday: lines(finished),
    today: lines(next),
    blockers: late.map((t) => `- ${t.title} (기한 ${shortDate(t.dueDate ?? date)} 지남)`).join('\n')
  }
}

/** 지난 기록 목록에서 한 줄로 보여 줄 글 */
export const firstLine = (log: ScrumLog): string => (log.today || log.yesterday || log.blockers).split('\n')[0]

/** 저장한 기록을 최근 날짜부터 정렬해 넣는다. 같은 날짜의 기록은 바꾼다. */
export const withLog = (logs: ScrumLog[], log: ScrumLog): ScrumLog[] =>
  [log, ...logs.filter((item) => item.date !== log.date)].sort((a, b) => b.date.localeCompare(a.date))

/** 홈에 보여 줄 기록: 오늘 것, 없으면 가장 최근 것 */
export const latestLog = (logs: ScrumLog[], now: string): ScrumLog | null =>
  logs.find((log) => log.date === now) ?? [...logs].sort((a, b) => b.date.localeCompare(a.date))[0] ?? null

export const DAILY_FIELDS = [
  ['yesterday', '어제 한 일', '어제(직전 기록 이후) 끝낸 일'],
  ['today', '오늘 할 일', '오늘 하려는 일'],
  ['blockers', '막히는 점', '진행을 막는 문제, 도움이 필요한 것']
] as const
