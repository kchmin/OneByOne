import type { RagDoc, RagMessage } from '@/shared/types'

/** 모든 분류를 뜻하는 값 (서버와 같다) */
export const ALL = '*'
/** 따로 등록하지 않아도 자동으로 검색되는 것 (서버와 같다) */
export const MEETINGS = '@meetings'
export const MEMOS = '@memos'
export const isBuiltin = (name: string): boolean => name === MEETINGS || name === MEMOS

/** 올릴 수 있는 파일의 확장자. 기존 앱의 파일 고르기 창과 같다. */
export const DOC_EXTENSIONS = ['pdf', 'docx', 'xlsx', 'pptx', 'hwpx', 'txt', 'md', 'csv', 'html', 'htm', 'json', 'log']

export function categoryLabel(name: string): string {
  return name === ALL ? '전체' : name === MEETINGS ? '회의록' : name === MEMOS ? '메모' : name || '미분류'
}

export function sizeLabel(chars: number): string {
  return chars >= 10000 ? `${(chars / 10000).toFixed(1)}만 자` : `${chars.toLocaleString()}자`
}

/** 문서가 있는 분류와 문서 수. 이름 순서이고 미분류는 맨 뒤에 둔다. */
export function categoriesOf(docs: RagDoc[]): [string, number][] {
  const counts = new Map<string, number>()
  for (const doc of docs) counts.set(doc.category, (counts.get(doc.category) ?? 0) + 1)
  return [...counts.entries()].sort((a, b) => (a[0] === '' ? 1 : b[0] === '' ? -1 : a[0].localeCompare(b[0], 'ko')))
}

/** 고른 분류의 문서가 모두 없어졌으면 전체로 돌아간다. */
export function categoryAfter(category: string, docs: RagDoc[]): string {
  return category !== ALL && !isBuiltin(category) && docs.length > 0 && !docs.some((doc) => doc.category === category) ? ALL : category
}

/** 대화 목록에 새 질문과 답을 붙인다. 이미 있는 것(같은 ID)은 다시 붙이지 않는다. */
export function mergeMessages(list: RagMessage[], added: RagMessage[]): RagMessage[] {
  const known = new Set(list.map((message) => message.id))
  return [...list, ...added.filter((message) => !known.has(message.id))]
}
