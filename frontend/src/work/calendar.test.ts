import { describe, expect, it } from 'vitest'
import { ymd } from '@/lib/dates'
import type { CalendarEvent, Task } from '@/shared/types'
import { itemsByDay, layoutCells, monthDays, shiftDays, shiftTask } from './calendar'

const local = (day: string, time = '09:00') => new Date(`${day}T${time}`).toISOString()

const event = (id: number, from: string, to: string | null, allDay = false): CalendarEvent => ({
  id,
  title: `일정${id}`,
  notes: '',
  location: '',
  startsAt: local(from),
  endsAt: to ? local(to, '18:00') : null,
  allDay
})

const task = (id: number, startDate: string | null, dueDate: string | null, status: Task['status'] = 'todo') =>
  ({ id, title: `할 일${id}`, startDate, dueDate, status }) as Task

describe('monthDays', () => {
  it('일요일부터 시작하는 6주를 만든다', () => {
    const days = monthDays(new Date(2026, 11, 1)).map(ymd)
    expect(days).toHaveLength(42)
    expect(days[0]).toBe('2026-11-29')
    expect(days[41]).toBe('2027-01-09')
  })
})

describe('itemsByDay', () => {
  it('기간이 있는 일정과 할 일은 모든 날짜에 들어간다', () => {
    const map = itemsByDay([event(1, '2026-12-14', '2026-12-16')], [], [task(2, '2026-12-15', '2026-12-16')])
    expect(map.get('2026-12-14')?.map((i) => i.key)).toEqual(['e1'])
    expect(map.get('2026-12-15')?.map((i) => i.key)).toEqual(['e1', 't2'])
    expect(map.get('2026-12-16')?.map((i) => [i.key, i.first, i.last])).toEqual([
      ['e1', false, true],
      ['t2', false, true]
    ])
  })

  it('한 날짜 안에서는 종일·기간 일정, 시각 있는 일정, 할 일(끝난 것은 뒤) 순이다', () => {
    const map = itemsByDay(
      [event(1, '2026-12-14', null), event(2, '2026-12-14', null, true)],
      [],
      [task(3, null, '2026-12-14', 'done'), task(4, null, '2026-12-14')]
    )
    expect(map.get('2026-12-14')?.map((i) => i.key)).toEqual(['e2', 'e1', 't4', 't3'])
  })

  it('기간이 없는 할 일은 달력에 나오지 않고, 한쪽만 있으면 그 하루에 나온다', () => {
    const map = itemsByDay([], [], [task(1, null, null), task(2, '2026-12-14', null)])
    expect([...map.keys()]).toEqual(['2026-12-14'])
    expect(map.get('2026-12-14')?.[0].multi).toBe(false)
  })
})

describe('layoutCells', () => {
  const days = monthDays(new Date(2026, 11, 1)).map(ymd)

  it('기간 항목은 한 주 안에서 같은 줄에 놓이고, 제목은 시작 칸에만 붙는다', () => {
    const cells = layoutCells(days, itemsByDay([event(1, '2026-12-14', '2026-12-16')], [], []))
    expect(cells.get('2026-12-14')?.lanes[0]?.label).toEqual({ days: 3, ends: true })
    expect(cells.get('2026-12-15')?.lanes[0]?.label).toBeUndefined()
    expect(cells.get('2026-12-16')?.lanes[0]?.key).toBe('e1')
  })

  it('주를 넘어가면 다음 주의 첫 칸에서 제목을 다시 쓴다', () => {
    const cells = layoutCells(days, itemsByDay([event(1, '2026-12-18', '2026-12-21')], [], []))
    expect(cells.get('2026-12-18')?.lanes[0]?.label).toEqual({ days: 2, ends: false })
    expect(cells.get('2026-12-20')?.lanes[0]?.label).toEqual({ days: 2, ends: true })
  })

  it('겹치는 기간은 다른 줄에 놓이고, 먼저 시작한 것이 위다. 빈 줄은 null로 채운다', () => {
    const cells = layoutCells(
      days,
      itemsByDay([event(1, '2026-12-14', '2026-12-16'), event(2, '2026-12-15', '2026-12-17')], [], [])
    )
    expect(cells.get('2026-12-15')?.lanes.map((i) => i?.key)).toEqual(['e1', 'e2'])
    expect(cells.get('2026-12-17')?.lanes.map((i) => i?.key ?? null)).toEqual([null, 'e2'])
  })

  it('하루짜리는 줄을 차지하지 않는다', () => {
    const cells = layoutCells(days, itemsByDay([event(1, '2026-12-14', null)], [], [task(2, null, '2026-12-14')]))
    expect(cells.get('2026-12-14')?.lanes).toEqual([])
    expect(cells.get('2026-12-14')?.singles.map((i) => i.key)).toEqual(['e1', 't2'])
  })
})

describe('옮기기', () => {
  it('시각은 그대로 두고 날짜만 옮긴다', () => {
    expect(shiftDays(local('2026-12-31', '14:30'), 1)).toBe(local('2027-01-01', '14:30'))
  })

  it('할 일은 있는 날짜만 옮긴다', () => {
    expect(shiftTask(task(1, '2026-12-14', '2026-12-16'), -2)).toEqual({ startDate: '2026-12-12', dueDate: '2026-12-14' })
    expect(shiftTask(task(1, null, '2026-12-16'), 3)).toEqual({ startDate: null, dueDate: '2026-12-19' })
  })
})
