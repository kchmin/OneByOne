import { describe, expect, it } from 'vitest'
import type { SearchResult } from '@/shared/types'
import { highlightParts, resultPath, whenLabel } from './search'

const result = (patch: Partial<SearchResult>): SearchResult => ({ kind: 'task', id: 1, title: '제목', snippet: '', date: null, ...patch })

describe('전체 검색', () => {
  it('찾은 말을 앞, 찾은 말, 뒤로 나눈다 (대소문자 무시, 처음 것만)', () => {
    expect(highlightParts('회의록 API Key 확인, api key 재발급', 'api key')).toEqual(['회의록 ', 'API Key', ' 확인, api key 재발급'])
    expect(highlightParts('없는 글', '검색')).toBeNull()
    expect(highlightParts('글', '')).toBeNull()
  })

  it('날짜 표시는 종류마다 다르다', () => {
    expect(whenLabel(result({ date: '2027-01-08' }))).toBe('기한 1.8 (금)')
    expect(whenLabel(result({ kind: 'scrum', date: '2027-01-08' }))).toBe('1.8 (금)')
    expect(whenLabel(result({ kind: 'event', date: new Date('2027-01-08T09:30').toISOString() }))).toBe('2027.01.08 (금) 09:30')
    expect(whenLabel(result({}))).toBe('')
  })

  it('할 일과 일정은 그 자리에서 열고, 나머지는 해당 화면으로 간다', () => {
    expect(resultPath(result({ kind: 'task' }))).toBeNull()
    expect(resultPath(result({ kind: 'event' }))).toBeNull()
    expect(resultPath(result({ kind: 'meeting', id: 12 }))).toBe('/meetings?meeting=12')
    expect(resultPath(result({ kind: 'memo', id: 5 }))).toBe('/memo?focus=5')
    expect(resultPath(result({ kind: 'scrum', date: '2027-01-08' }))).toBe('/scrum?daily=2027-01-08')
  })
})
