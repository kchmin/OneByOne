import { dayDiff, daysBetween, ymd } from '@/lib/dates'
import type { Sprint, Task } from '@/shared/types'
import { pointsOf } from './WorkContext'

// 스크럼 화면의 계산. 기존 앱의 ScrumView.tsx에서 옮겼다.

const byPosition = (a: Task, b: Task): number => a.position - b.position || a.id - b.id

/** 보여 줄 스프린트: 고른 것 → 진행 중 → 가장 먼저 시작하는 예정 → 가장 최근 것 */
export function pickSprint(sprints: Sprint[], selectedId: number | null): Sprint | null {
  return (
    sprints.find((s) => s.id === selectedId) ??
    sprints.find((s) => s.status === 'active') ??
    [...sprints].reverse().find((s) => s.status === 'planned') ??
    sprints[0] ??
    null
  )
}

/** 백로그: 스프린트에 넣지 않았고 끝내지 않은 할 일 */
export const backlogOf = (tasks: Task[]): Task[] =>
  tasks.filter((t) => t.sprintId === null && t.status !== 'done').sort(byPosition)

export const sprintTasksOf = (tasks: Task[], sprintId: number): Task[] =>
  tasks.filter((t) => t.sprintId === sprintId).sort(byPosition)

export const pointsSum = (tasks: Task[]): number => tasks.reduce((sum, t) => sum + pointsOf(t), 0)

export interface SprintProgress {
  /** 전체 포인트 */
  total: number
  /** 끝낸 포인트 */
  burned: number
  /** 끝내지 못한 할 일의 수 */
  left: number
  /** 0~100 */
  percent: number
}

export function sprintProgress(tasks: Task[]): SprintProgress {
  const total = pointsSum(tasks)
  const burned = pointsSum(tasks.filter((t) => t.status === 'done'))
  return {
    total,
    burned,
    left: tasks.filter((t) => t.status !== 'done').length,
    percent: total ? Math.round((burned / total) * 100) : 0
  }
}

/** 머리글에 적는 남은 기간 */
export function remainingLabel(sprint: Sprint, now: string): string {
  if (sprint.status === 'done') return '종료됨'
  if (now < sprint.startDate) return `시작까지 ${dayDiff(now, sprint.startDate)}일`
  const left = dayDiff(now, sprint.endDate)
  return left >= 0 ? `종료까지 ${left}일` : `종료일 ${-left}일 지남`
}

export interface BurndownData {
  /** 스프린트의 날짜들 */
  days: string[]
  total: number
  /** 시작할 때와 각 날짜가 끝났을 때 남은 포인트. 아직 오지 않은 날은 없다. */
  actual: number[]
}

/** 남은 포인트가 날마다 어떻게 줄었는지 */
export function burndownOf(sprint: Sprint, tasks: Task[], now: string): BurndownData {
  const days = daysBetween(sprint.startDate, sprint.endDate)
  const total = pointsSum(tasks)
  const actual = [total]
  for (const day of days) {
    if (day > now) break
    const burned = pointsSum(
      tasks.filter((t) => t.status === 'done' && t.completedAt && ymd(new Date(t.completedAt)) <= day)
    )
    actual.push(total - burned)
  }
  return { days, total, actual }
}
