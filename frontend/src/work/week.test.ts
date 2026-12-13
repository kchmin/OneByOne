import { describe, expect, it } from 'vitest'
import type { CalendarEvent, MeetingSummary, Task } from '@/shared/types'
import { clockLabel, dragPreview, hourAfter, timeAtOffset, weekColumns, weekDays } from './week'

const at = (day: string, time: string) => new Date(`${day}T${time}`).toISOString()

const event = (id: number, startsAt: string, endsAt: string | null, allDay = false): CalendarEvent => ({
  id,
  title: `일정${id}`,
  notes: '',
  location: '회의실',
  startsAt,
  endsAt,
  allDay
})

const task = (id: number, patch: Partial<Task>) =>
  ({ id, title: `할 일${id}`, status: 'todo', assignee: '', startDate: null, dueDate: null, startTime: null, endTime: null, ...patch }) as Task

const DAY = '2026-12-15'
const days = weekDays(new Date(2026, 11, 13), 7)
const column = (events: CalendarEvent[], tasks: Task[] = [], meetings: MeetingSummary[] = [], now = '2026-12-13') =>
  weekColumns(days, events, meetings, tasks, now)[2]

describe('weekDays', () => {
  it('시작 날짜부터 이어지는 날짜를 만든다', () => {
    expect(days).toHaveLength(7)
    expect(days[6].getDate()).toBe(19)
    expect(weekDays(new Date(2026, 11, 31), 2)[1].getMonth()).toBe(0)
  })
})

describe('weekColumns', () => {
  it('시각이 있는 하루짜리 일정은 시간대에 놓는다', () => {
    const { blocks, allDay } = column([event(1, at(DAY, '09:30'), at(DAY, '11:00'))])
    expect(allDay).toEqual([])
    expect(blocks.map((b) => [b.key, b.start, b.end, b.sub])).toEqual([['e1', 570, 660, '회의실']])
  })

  it('끝나는 시각이 없으면 한 시간, 너무 짧으면 15분으로 그린다', () => {
    const { blocks } = column([event(1, at(DAY, '09:00'), null), event(2, at(DAY, '13:00'), at(DAY, '13:05'))])
    expect(blocks.map((b) => b.end - b.start)).toEqual([60, 15])
  })

  it('종일 일정과 여러 날 일정은 위쪽 줄에, 걸친 날짜마다 놓는다', () => {
    const columns = weekColumns(
      days,
      [event(1, at(DAY, '00:00'), null, true), event(2, at('2026-12-16', '09:00'), at('2026-12-17', '18:00'))],
      [],
      [],
      '2026-12-13'
    )
    expect(columns.map((c) => c.allDay.map((i) => i.key))).toEqual([[], [], ['e1'], ['e2'], ['e2'], [], []])
    expect(columns.every((c) => c.blocks.length === 0)).toBe(true)
  })

  it('시각을 정한 하루짜리 할 일만 시간대에 놓는다', () => {
    const { blocks, allDay } = column(
      [],
      [
        task(1, { dueDate: DAY, startTime: '14:00', endTime: '15:30' }),
        task(2, { dueDate: DAY, startTime: '16:00' }),
        task(3, { dueDate: DAY }),
        task(4, { startDate: '2026-12-14', dueDate: DAY, startTime: '10:00' })
      ]
    )
    expect(blocks.map((b) => [b.key, b.start, b.end])).toEqual([
      ['t1', 840, 930],
      ['t2', 960, 1020]
    ])
    expect(allDay.map((i) => i.key)).toEqual(['t3', 't4'])
  })

  it('기한이 지난 끝나지 않은 할 일을 표시한다', () => {
    const { allDay } = column([], [task(1, { dueDate: DAY }), task(2, { dueDate: DAY, status: 'done' })], [], '2026-12-16')
    expect(allDay.map((i) => i.kind === 'task' && [i.isDone, i.isOverdue])).toEqual([
      [false, true],
      [true, false]
    ])
  })

  it('시간이 겹치면 옆 칸으로, 끝난 뒤에 시작하면 같은 칸으로 간다', () => {
    const { blocks, cols } = column([
      event(1, at(DAY, '09:00'), at(DAY, '10:00')),
      event(2, at(DAY, '09:30'), at(DAY, '10:30')),
      event(3, at(DAY, '10:00'), at(DAY, '11:00'))
    ])
    expect(blocks.map((b) => [b.key, b.col])).toEqual([
      ['e1', 0],
      ['e2', 1],
      ['e3', 0]
    ])
    expect(cols).toBe(2)
  })

  it('회의는 끝난 시각까지, 진행 중이면 한 시간으로 그린다', () => {
    const meeting = (id: number, endedAt: string | null) =>
      ({ id, title: '회의', place: '3층', startedAt: at(DAY, '10:00'), endedAt }) as MeetingSummary
    const { blocks } = column([], [], [meeting(1, at(DAY, '10:05')), meeting(2, null)])
    expect(blocks.map((b) => [b.kind, b.end - b.start])).toEqual([
      ['meeting', 60],
      ['meeting', 20]
    ])
  })
})

describe('dragPreview', () => {
  it('옮길 때는 길이를 유지하고 하루 안에 머문다', () => {
    expect(dragPreview('move', 540, 600, 45)).toEqual({ start: 585, end: 645 })
    expect(dragPreview('move', 540, 600, -900)).toEqual({ start: 0, end: 60 })
    expect(dragPreview('move', 540, 600, 2000)).toEqual({ start: 1380, end: 1440 })
  })

  it('늘일 때는 시작을 두고 끝만 바꾸며 15분보다 짧아지지 않는다', () => {
    expect(dragPreview('resize', 540, 600, 30)).toEqual({ start: 540, end: 630 })
    expect(dragPreview('resize', 540, 600, -300)).toEqual({ start: 540, end: 555 })
    expect(dragPreview('resize', 540, 600, 2000)).toEqual({ start: 540, end: 1440 })
  })
})

describe('시각', () => {
  it('높이를 30분 단위 시각으로 바꾼다', () => {
    expect(timeAtOffset(0)).toBe('00:00')
    expect(timeAtOffset(48 * 9 + 30)).toBe('09:30')
    expect(timeAtOffset(99999)).toBe('23:30')
    expect(timeAtOffset(-5)).toBe('00:00')
  })

  it('분을 시각으로, 시각의 한 시간 뒤', () => {
    expect(clockLabel(605)).toBe('10:05')
    expect(hourAfter('09:30')).toBe('10:30')
    expect(hourAfter('23:30')).toBe('23:59')
  })
})
