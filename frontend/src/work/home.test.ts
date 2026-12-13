import { describe, expect, it } from 'vitest'
import type { CalendarEvent, MeetingSummary, Task } from '@/shared/types'
import { agendaOf, dayName, homeTasks, weekOf } from './home'

const NOW = '2026-12-16' // 수요일
const at = (day: string, time: string) => new Date(`${day}T${time}`).toISOString()

const event = (id: number, startsAt: string, endsAt: string | null = null, allDay = false): CalendarEvent => ({
  id,
  title: `일정${id}`,
  notes: '',
  location: '회의실',
  startsAt,
  endsAt,
  allDay
})

const task = (id: number, patch: Partial<Task> = {}) =>
  ({
    id,
    title: `할 일${id}`,
    status: 'todo',
    assignee: '',
    position: id,
    startDate: null,
    dueDate: null,
    startTime: null,
    endTime: null,
    completedAt: null,
    ...patch
  }) as Task

const meeting = (id: number, startedAt: string) => ({ id, title: `회의${id}`, place: '3층', startedAt, endedAt: null }) as MeetingSummary

describe('agendaOf', () => {
  it('그 날짜의 일정, 회의, 할 일을 시간순으로 모은다', () => {
    const items = agendaOf(
      [event(1, at(NOW, '15:00')), event(2, at(NOW, '00:00'), null, true), event(3, at('2026-12-15', '09:00'), at('2026-12-17', '18:00')), event(4, at('2026-12-17', '09:00'))],
      [meeting(1, at(NOW, '10:00')), meeting(2, at('2026-12-15', '10:00'))],
      [
        task(1, { dueDate: NOW, startTime: '11:00', endTime: '12:00' }),
        task(2, { dueDate: NOW }),
        task(3, { dueDate: NOW, status: 'done' }),
        task(4, { startDate: '2026-12-14', dueDate: '2026-12-18' }),
        task(5, { dueDate: '2026-12-17' }),
        task(6)
      ],
      NOW
    )
    expect(items.map((i) => [i.key, i.time])).toEqual([
      ['e2', '종일'],
      ['e3', '12.15 (화) ~ 12.17 (목)'],
      ['m1', '10:00'],
      ['t1', '11:00~12:00'],
      ['e1', '15:00'],
      ['t2', '할 일'],
      ['t4', '12.14 (월) ~ 12.18 (금)'],
      ['t3', '할 일']
    ])
    expect(items.find((i) => i.key === 't3')?.isDone).toBe(true)
  })
})

describe('weekOf', () => {
  it('오늘을 가운데 둔 7일을 만들고, 넘기면 가운데가 옮겨진다', () => {
    const week = weekOf([], [], [], NOW, 0)
    expect(week.map((d) => d.day)).toEqual(['2026-12-13', '2026-12-14', '2026-12-15', NOW, '2026-12-17', '2026-12-18', '2026-12-19'])
    expect(week.map((d) => d.diff)).toEqual([-3, -2, -1, 0, 1, 2, 3])
    expect(weekOf([], [], [], NOW, 2)[3].day).toBe('2026-12-18')
  })

  it('하루 안에서는 종일·기간 일정, 시각 있는 것, 시각 없는 할 일, 끝낸 일 순이다', () => {
    const today = weekOf(
      [event(1, at(NOW, '15:00')), event(2, at(NOW, '00:00'), null, true)],
      [meeting(1, at(NOW, '10:00'))],
      [task(1, { dueDate: NOW, status: 'done' }), task(2, { dueDate: NOW }), task(3, { dueDate: NOW, startTime: '09:00' })],
      NOW,
      0
    )[3]
    expect(today.items.map((i) => [i.key, i.time])).toEqual([
      ['e2', ''],
      ['t3', '09:00'],
      ['m1', '10:00'],
      ['e1', '15:00'],
      ['t2', ''],
      ['t1', '']
    ])
  })

  it('기한이 지난 끝내지 않은 일을 표시한다', () => {
    const yesterday = weekOf([], [], [task(1, { dueDate: '2026-12-15' }), task(2, { dueDate: '2026-12-15', status: 'done' })], NOW, 0)[2]
    expect(yesterday.items.map((i) => [i.isOverdue, i.isDone])).toEqual([
      [true, false],
      [false, true]
    ])
  })
})

describe('homeTasks', () => {
  const groups = homeTasks(
    [
      task(1, { dueDate: NOW }),
      task(2, { dueDate: '2026-12-19' }),
      task(3, { dueDate: '2026-12-20' }),
      task(4, { dueDate: '2026-12-10', position: 9 }),
      task(5, { dueDate: '2026-12-01' }),
      task(6, { status: 'doing' }),
      task(7, { position: 1 }),
      task(8, { startDate: NOW }),
      task(9, { status: 'done', dueDate: '2026-12-01', completedAt: at('2026-12-13', '10:00') }),
      task(10, { status: 'done', completedAt: at('2026-12-12', '10:00') })
    ],
    NOW
  )
  const ids = (list: Task[]) => list.map((t) => t.id)

  it('오늘까지와 사흘 안의 일', () => {
    expect(ids(groups.dueToday)).toEqual([1])
    expect(ids(groups.soon)).toEqual([2])
  })

  it('밀린 일은 오래된 것부터, 끝낸 일은 빼고', () => {
    expect(ids(groups.late)).toEqual([5, 4])
  })

  it('기간 없는 일은 정한 순서대로, 시작일만 있는 일은 뺀다', () => {
    expect(ids(groups.noDate)).toEqual([7, 6])
    expect(ids(groups.doing)).toEqual([6])
  })

  it('이번 주에 끝낸 일은 일요일부터 센다', () => {
    expect(ids(groups.doneThisWeek)).toEqual([9])
  })
})

it('날짜 이름', () => {
  const wed = new Date('2026-12-16T00:00')
  expect([dayName(0, wed), dayName(1, wed), dayName(-1, wed), dayName(3, wed)]).toEqual(['오늘', '내일', '어제', '수'])
})
