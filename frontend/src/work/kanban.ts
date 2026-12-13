import type { Task, TaskStatus } from '@/shared/types'

export const COLUMNS: TaskStatus[] = ['todo', 'doing', 'done']

/** 그 칸의 카드를 놓인 순서대로 */
export function cardsOf(tasks: Task[], status: TaskStatus): Task[] {
  return tasks.filter((t) => t.status === status).sort((a, b) => a.position - b.position || a.id - b.id)
}

/**
 * 카드를 끼워 넣을 자리의 순서 값을 정한다. 앞뒤 카드의 가운데 값을 써서 다른 카드는 건드리지 않는다.
 *
 * @param others 옮기는 카드를 뺀, 그 칸의 카드들 (놓인 순서대로)
 * @param index 몇 번째 카드 앞에 놓을지. 카드 수 이상이면 맨 뒤
 */
export function positionAt(others: Task[], index: number): number {
  const at = Math.max(0, Math.min(index, others.length))
  const before = others[at - 1]?.position
  const after = others[at]?.position
  if (before !== undefined && after !== undefined) return (before + after) / 2
  if (before !== undefined) return before + 1
  if (after !== undefined) return after - 1
  return 1
}

/**
 * 마우스의 높이로 끼워 넣을 자리를 정한다: 처음으로 "위쪽 절반"에 마우스가 걸리는 카드의 앞.
 *
 * @param boxes 그 칸의 카드들의 위치 (옮기는 카드는 뺀다)
 */
export function dropIndex(boxes: { top: number; height: number }[], y: number): number {
  const index = boxes.findIndex((box) => y < box.top + box.height / 2)
  return index < 0 ? boxes.length : index
}
