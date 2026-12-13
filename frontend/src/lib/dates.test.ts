import { describe, expect, it } from 'vitest'
import { addDays, dayDiff, daysBetween, rangeLabel, shortDate, toLocalInput, ymd } from './dates'

describe('dates', () => {
  it('짧은 날짜에 요일을 붙인다', () => {
    expect(shortDate('2026-12-18')).toBe('12.18 (금)')
  })

  it('기간은 있는 쪽만 보여 주고, 같은 날이면 하루만 보여 준다', () => {
    expect(rangeLabel('2026-12-05', '2026-12-08')).toBe('12.5 (토) ~ 12.8 (화)')
    expect(rangeLabel('2026-12-05', null)).toBe('12.5 (토) ~')
    expect(rangeLabel(null, '2026-12-08')).toBe('~ 12.8 (화)')
    expect(rangeLabel('2026-12-08', '2026-12-08')).toBe('12.8 (화)')
    expect(rangeLabel(null, null)).toBe('')
  })

  it('날짜를 옮기고 차이를 센다 (달과 해를 넘어서도)', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28')
    expect(dayDiff('2026-12-30', '2027-01-02')).toBe(3)
  })

  it('기간의 날짜 목록은 92일까지만 만든다', () => {
    expect(daysBetween('2026-12-30', '2027-01-01')).toEqual(['2026-12-30', '2026-12-31', '2027-01-01'])
    expect(daysBetween('2026-01-01', '2026-12-31')).toHaveLength(92)
    expect(daysBetween('2026-12-31', '2026-12-01')).toEqual(['2026-12-31'])
  })

  it('입력 칸의 값은 이 PC의 시각이다', () => {
    const local = new Date(2026, 11, 18, 9, 5)
    expect(toLocalInput(local.toISOString())).toBe('2026-12-18T09:05')
    expect(ymd(local)).toBe('2026-12-18')
  })
})
