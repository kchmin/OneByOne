import { describe, expect, it } from 'vitest'
import type { Sprint, Task } from '@/shared/types'
import { backlogOf, burndownOf, pickSprint, remainingLabel, sprintProgress, sprintTasksOf } from './scrum'

const sprint = (patch: Partial<Sprint>): Sprint => ({
  id: 1,
  name: '스프린트',
  goal: '',
  startDate: '2027-01-04',
  endDate: '2027-01-08',
  status: 'planned',
  ...patch
})
const task = (patch: Partial<Task>) =>
  ({ id: 1, title: '할 일', status: 'todo', sprintId: null, points: null, position: 1, completedAt: null, ...patch }) as Task
/** 그 날짜의 낮 12시 (이 PC의 시간대) */
const at = (day: string) => new Date(`${day}T12:00`).toISOString()

describe('보여 줄 스프린트', () => {
  // 목록은 최근에 시작하는 것부터 온다.
  const list = [
    sprint({ id: 4, status: 'planned', startDate: '2027-02-01' }),
    sprint({ id: 3, status: 'planned', startDate: '2027-01-18' }),
    sprint({ id: 2, status: 'active' }),
    sprint({ id: 1, status: 'done', startDate: '2026-12-01' })
  ]

  it('고른 것이 먼저', () => expect(pickSprint(list, 1)?.id).toBe(1))
  it('고르지 않았으면 진행 중인 것', () => expect(pickSprint(list, null)?.id).toBe(2))
  it('진행 중인 것이 없으면 가장 먼저 시작하는 예정', () =>
    expect(pickSprint(list.filter((s) => s.status !== 'active'), null)?.id).toBe(3))
  it('둘 다 없으면 가장 최근 것, 하나도 없으면 없음', () => {
    expect(pickSprint([sprint({ id: 9, status: 'done' }), sprint({ id: 8, status: 'done' })], null)?.id).toBe(9)
    expect(pickSprint([], null)).toBeNull()
  })
  it('지워진 스프린트를 고른 채면 다시 고른다', () => expect(pickSprint(list, 99)?.id).toBe(2))
})

describe('백로그와 스프린트의 할 일', () => {
  const tasks = [
    task({ id: 1, position: 3 }),
    task({ id: 2, position: 1 }),
    task({ id: 3, status: 'done' }),
    task({ id: 4, sprintId: 7, position: 2 }),
    task({ id: 5, sprintId: 7, position: 1, status: 'done' }),
    task({ id: 6, sprintId: 8 })
  ]

  it('백로그는 스프린트에 없고 끝내지 않은 것, 순서대로', () => expect(backlogOf(tasks).map((t) => t.id)).toEqual([2, 1]))
  it('스프린트의 할 일은 끝낸 것도 포함', () => expect(sprintTasksOf(tasks, 7).map((t) => t.id)).toEqual([5, 4]))
})

describe('진행 상황', () => {
  it('포인트를 적지 않은 할 일은 1점으로 센다', () => {
    const tasks = [task({ points: 5, status: 'done' }), task({ points: 3 }), task({ status: 'doing' }), task({ status: 'done' })]
    expect(sprintProgress(tasks)).toEqual({ total: 10, burned: 6, left: 2, percent: 60 })
  })
  it('할 일이 없으면 0%', () => expect(sprintProgress([])).toEqual({ total: 0, burned: 0, left: 0, percent: 0 }))
})

describe('남은 기간', () => {
  const s = sprint({ status: 'active' })
  it('시작 전', () => expect(remainingLabel(s, '2027-01-01')).toBe('시작까지 3일'))
  it('진행 중', () => expect(remainingLabel(s, '2027-01-06')).toBe('종료까지 2일'))
  it('마지막 날', () => expect(remainingLabel(s, '2027-01-08')).toBe('종료까지 0일'))
  it('종료일이 지남', () => expect(remainingLabel(s, '2027-01-11')).toBe('종료일 3일 지남'))
  it('종료한 스프린트', () => expect(remainingLabel(sprint({ status: 'done' }), '2027-01-06')).toBe('종료됨'))
})

describe('번다운', () => {
  const s = sprint({})
  const tasks = [
    task({ id: 1, points: 5, status: 'done', completedAt: at('2027-01-05') }),
    task({ id: 2, points: 3, status: 'done', completedAt: at('2027-01-06') }),
    task({ id: 3, points: 2 })
  ]

  it('오늘까지만 그린다', () => {
    const data = burndownOf(s, tasks, '2027-01-06')
    expect(data.days).toHaveLength(5)
    expect(data.total).toBe(10)
    expect(data.actual).toEqual([10, 10, 5, 2])
  })
  it('시작 전에는 시작점만', () => expect(burndownOf(s, tasks, '2027-01-01').actual).toEqual([10]))
  it('끝난 뒤에는 모든 날', () => expect(burndownOf(s, tasks, '2027-02-01').actual).toEqual([10, 10, 5, 2, 2, 2]))
  it('스프린트 시작 전에 끝낸 일은 첫날부터 빠져 있다', () =>
    expect(burndownOf(s, [task({ points: 4, status: 'done', completedAt: at('2027-01-02') })], '2027-01-04').actual).toEqual([4, 0]))
})
