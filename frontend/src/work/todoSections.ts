import type { Task } from '@/shared/types'

export type TodoFilter = 'open' | 'today' | 'done' | 'all'

export interface TodoSection {
  name: string
  tasks: Task[]
}

/** 정렬 기준 날짜: 종료일(기한)이 있으면 그것, 없으면 시작일 */
const keyDate = (task: Task): string | null => task.dueDate ?? task.startDate

/** 기한이 가까운 순, 기간 없는 것은 뒤로 */
function byDue(a: Task, b: Task): number {
  const x = keyDate(a)
  const y = keyDate(b)
  if (x !== y) {
    if (!x) return 1
    if (!y) return -1
    return x < y ? -1 : 1
  }
  return b.priority - a.priority || a.position - b.position
}

/**
 * 할 일을 화면에 보여 줄 묶음으로 나눈다. 기존 앱의 할 일 목록과 같은 규칙이다.
 *
 * @param now 오늘 (YYYY-MM-DD)
 * @param tag 고른 태그가 있으면 그 태그가 붙은 할 일만
 */
export function todoSections(all: Task[], filter: TodoFilter, now: string, tag: string | null): TodoSection[] {
  const tasks = tag ? all.filter((t) => t.tags.includes(tag)) : all
  const open = tasks.filter((t) => t.status !== 'done').sort(byDue)
  const done = tasks
    .filter((t) => t.status === 'done')
    .sort((a, b) => (b.completedAt ?? '').localeCompare(a.completedAt ?? ''))
  if (filter === 'done') return [{ name: '완료', tasks: done }]
  const overdue = (t: Task): boolean => !!t.dueDate && t.dueDate < now
  // 오늘이 기한이거나, 기간이 이미 시작되어 진행 중인 일
  const current = (t: Task): boolean => !overdue(t) && (t.dueDate === now || (!!t.startDate && t.startDate <= now))
  if (filter === 'today') return [{ name: '오늘 할 일', tasks: open.filter((t) => overdue(t) || current(t)) }]
  const groups = [
    { name: '기한 지남', tasks: open.filter(overdue) },
    { name: '오늘', tasks: open.filter(current) },
    { name: '예정', tasks: open.filter((t) => !overdue(t) && !current(t) && !!keyDate(t)) },
    { name: '기간 없음', tasks: open.filter((t) => !keyDate(t)) }
  ]
  if (filter === 'all') groups.push({ name: '완료', tasks: done })
  return groups.filter((g) => g.tasks.length > 0)
}

/** 할 일에 붙은 모든 태그 (가나다순) */
export function allTags(tasks: Task[]): string[] {
  return [...new Set(tasks.flatMap((t) => t.tags))].sort((a, b) => a.localeCompare(b, 'ko'))
}
