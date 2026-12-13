import { formatDate, shortDate } from '@/lib/dates'
import type { SearchResult } from '@/shared/types'

// 전체 검색 창의 규칙. 기존 앱의 SearchDialog.tsx와 App.tsx(openResult)에서 옮겼다.

export type SearchKind = SearchResult['kind']

export const KIND_LABEL: Record<SearchKind, string> = {
  meeting: '회의',
  task: '할 일',
  event: '일정',
  memo: '메모',
  scrum: '데일리 스크럼'
}

/** 결과를 보여 주는 순서 */
export const KIND_ORDER: SearchKind[] = ['task', 'event', 'meeting', 'memo', 'scrum']

/** 입력을 멈춘 뒤 찾기 시작할 때까지 기다리는 시간 */
export const SEARCH_DELAY_MS = 180

/** 결과 오른쪽에 적는 날짜 */
export function whenLabel(result: SearchResult): string {
  if (!result.date) return ''
  if (result.kind === 'task') return `기한 ${shortDate(result.date)}`
  if (result.kind === 'scrum') return shortDate(result.date)
  return formatDate(result.date)
}

/** 찾은 말을 굵게 표시할 수 있게 글을 [앞, 찾은 말, 뒤]로 나눈다. 없으면 null */
export function highlightParts(text: string, query: string): [string, string, string] | null {
  const at = query ? text.toLowerCase().indexOf(query.toLowerCase()) : -1
  if (at < 0) return null
  return [text.slice(0, at), text.slice(at, at + query.length), text.slice(at + query.length)]
}

/**
 * 결과를 눌렀을 때 옮겨 갈 주소. 할 일과 일정은 그 자리에서 편집 창을 열므로 null이다.
 * 메모는 메모판에서 그 메모지를 찾아 강조하고, 데일리 스크럼은 그 날짜의 기록을 연다.
 */
export function resultPath(result: SearchResult): string | null {
  if (result.kind === 'meeting') return `/meetings?meeting=${result.id}`
  if (result.kind === 'memo') return `/memo?focus=${result.id}`
  if (result.kind === 'scrum') return result.date ? `/scrum?daily=${result.date}` : '/scrum'
  return null
}
