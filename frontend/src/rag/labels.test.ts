import { describe, expect, it } from 'vitest'
import type { RagDoc, RagMessage } from '@/shared/types'
import { ALL, MEETINGS, MEMOS, categoriesOf, categoryAfter, categoryLabel, mergeMessages, sizeLabel } from './labels'

const doc = (id: number, category: string): RagDoc => ({
  id,
  title: `문서 ${id}`,
  category,
  sourceName: '',
  chars: 10,
  chunks: 1,
  createdAt: '2026-12-13T00:00:00Z'
})

describe('문서 Q&A의 이름표', () => {
  it('분류 이름: 전체, 미분류, 그 밖에는 이름 그대로', () => {
    expect(categoryLabel(ALL)).toBe('전체')
    expect(categoryLabel('')).toBe('미분류')
    expect(categoryLabel('인사 규정')).toBe('인사 규정')
    expect(categoryLabel(MEETINGS)).toBe('회의록')
    expect(categoryLabel(MEMOS)).toBe('메모')
  })

  it('글자 수: 만 자부터는 만 단위로 줄인다', () => {
    expect(sizeLabel(0)).toBe('0자')
    expect(sizeLabel(9999)).toBe('9,999자')
    expect(sizeLabel(10000)).toBe('1.0만 자')
    expect(sizeLabel(123456)).toBe('12.3만 자')
  })

  it('분류 목록: 문서 수를 세고, 이름 순서(한글이 영문보다 먼저)로 두되 미분류는 맨 뒤', () => {
    const docs = [doc(1, '제품'), doc(2, ''), doc(3, '계약서'), doc(4, '제품'), doc(5, 'API')]

    expect(categoriesOf(docs)).toEqual([
      ['계약서', 1],
      ['제품', 2],
      ['API', 1],
      ['', 1]
    ])
    expect(categoriesOf([])).toEqual([])
  })

  it('고른 분류의 문서가 모두 없어지면 전체로 돌아간다', () => {
    const docs = [doc(1, '제품'), doc(2, '')]

    expect(categoryAfter('제품', docs)).toBe('제품')
    expect(categoryAfter('', docs)).toBe('')
    expect(categoryAfter('계약서', docs)).toBe(ALL)
    expect(categoryAfter(ALL, docs)).toBe(ALL)
    // 회의록과 메모는 문서가 아니므로 그대로 둔다.
    expect(categoryAfter(MEETINGS, docs)).toBe(MEETINGS)
    expect(categoryAfter(MEMOS, docs)).toBe(MEMOS)
    // 문서가 하나도 없을 때는 그대로 둔다 (기존 앱과 같다).
    expect(categoryAfter('계약서', [])).toBe('계약서')
  })

  it('대화에 새 질문과 답을 붙일 때 이미 있는 것은 다시 붙이지 않는다', () => {
    const message = (id: number, role: RagMessage['role']): RagMessage => ({
      id,
      category: ALL,
      role,
      content: `글 ${id}`,
      sources: [],
      createdAt: '2026-12-13T00:00:00Z'
    })
    const list = [message(1, 'user'), message(2, 'assistant'), message(3, 'user')]

    expect(mergeMessages(list, [message(3, 'user'), message(4, 'assistant')]).map((m) => m.id)).toEqual([1, 2, 3, 4])
    expect(mergeMessages([], [message(5, 'user'), message(6, 'assistant')]).map((m) => m.id)).toEqual([5, 6])
  })
})
