import { describe, expect, it } from 'vitest'
import { fileNameOf, rangeOf, titleOf } from './range'

describe('보고서 기간', () => {
  // 2026-12-13은 일요일, 2026-12-14는 월요일
  const sunday = new Date(2026, 11, 13, 15, 0)
  const monday = new Date(2026, 11, 14, 0, 30)

  it('이번 주는 월요일부터 일요일까지', () => {
    expect(rangeOf('thisWeek', sunday)).toEqual(['2026-12-07', '2026-12-13'])
    expect(rangeOf('thisWeek', monday)).toEqual(['2026-12-14', '2026-12-20'])
    expect(rangeOf('thisWeek', new Date(2026, 11, 16))).toEqual(['2026-12-14', '2026-12-20'])
  })

  it('지난 주', () => {
    expect(rangeOf('lastWeek', sunday)).toEqual(['2026-11-30', '2026-12-06'])
    expect(rangeOf('lastWeek', monday)).toEqual(['2026-12-07', '2026-12-13'])
  })

  it('이번 달과 지난 달은 1일부터 말일까지', () => {
    expect(rangeOf('thisMonth', sunday)).toEqual(['2026-12-01', '2026-12-31'])
    expect(rangeOf('lastMonth', sunday)).toEqual(['2026-11-01', '2026-11-30'])
    expect(rangeOf('thisMonth', new Date(2028, 1, 10))).toEqual(['2028-02-01', '2028-02-29'])
  })

  it('해가 바뀌는 때', () => {
    expect(rangeOf('lastMonth', new Date(2027, 0, 5))).toEqual(['2026-12-01', '2026-12-31'])
    expect(rangeOf('thisWeek', new Date(2027, 0, 1))).toEqual(['2026-12-28', '2027-01-03'])
  })

  it('제목', () => {
    expect(titleOf('thisWeek')).toBe('주간 업무 보고')
    expect(titleOf('lastWeek')).toBe('주간 업무 보고')
    expect(titleOf('thisMonth')).toBe('월간 업무 보고')
    expect(titleOf('lastMonth')).toBe('월간 업무 보고')
    expect(titleOf('custom')).toBe('업무 보고')
  })

  it('파일 이름', () => {
    expect(fileNameOf('주간 업무 보고', '2026-12-07', '2026-12-13')).toBe('주간업무보고_2026-12-07_2026-12-13.md')
    expect(fileNameOf('a/b:c', '2026-12-07', '2026-12-13')).toBe('a_b_c_2026-12-07_2026-12-13.md')
  })
})
