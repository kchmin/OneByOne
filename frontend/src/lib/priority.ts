/**
 * 할 일의 중요도 색: 빨강, 노랑, 녹색. 고르지 않으면 색이 없다(값 0).
 * 값이 클수록 중요하다. 예전의 "중요 표시"(값 1)는 노랑에 해당한다.
 * 색 값은 index.css의 --priority-*에 있다.
 */
export const PRIORITIES = [
  { value: 2, name: '빨강', label: '높음', dot: 'bg-priority-high', edge: 'shadow-[inset_4px_0_0_var(--priority-high)]' },
  { value: 1, name: '노랑', label: '중간', dot: 'bg-priority-mid', edge: 'shadow-[inset_4px_0_0_var(--priority-mid)]' },
  { value: -1, name: '녹색', label: '낮음', dot: 'bg-priority-low', edge: 'shadow-[inset_4px_0_0_var(--priority-low)]' }
] as const

/** 그 값에 해당하는 색. 색을 고르지 않은 할 일이면 null */
export function priorityOf(priority: number): (typeof PRIORITIES)[number] | null {
  if (priority >= 2) return PRIORITIES[0]
  if (priority === 1) return PRIORITIES[1]
  if (priority < 0) return PRIORITIES[2]
  return null
}

/** 줄이나 카드의 왼쪽 끝에 두르는 중요도 색 띠의 클래스. 색을 고르지 않았으면 띠가 없다. */
export function priorityEdge(priority: number): string | undefined {
  return priorityOf(priority)?.edge
}
