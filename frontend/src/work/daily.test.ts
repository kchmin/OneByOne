import { describe, expect, it } from 'vitest'
import type { ScrumLog, Sprint, Task } from '@/shared/types'
import { draftOf, firstLine, latestLog, withLog } from './daily'

const task = (patch: Partial<Task>) =>
  ({ id: 1, title: '할 일', status: 'todo', sprintId: null, dueDate: null, completedAt: null, ...patch }) as Task
const log = (date: string, patch: Partial<ScrumLog> = {}): ScrumLog => ({ id: 1, date, yesterday: '', today: '', blockers: '', ...patch })
const sprint = (patch: Partial<Sprint>): Sprint => ({ id: 7, name: 's', goal: '', startDate: '2027-01-04', endDate: '2027-01-17', status: 'active', ...patch })
const at = (day: string) => new Date(`${day}T12:00`).toISOString()

describe('할 일에서 자동 채우기', () => {
  it('어제 한 일: 직전 기록부터 그 날짜 전까지 끝낸 일', () => {
    const tasks = [
      task({ title: '기록 전에 끝냄', status: 'done', completedAt: at('2027-01-05') }),
      task({ title: '기록한 날 끝냄', status: 'done', completedAt: at('2027-01-06') }),
      task({ title: '어제 끝냄', status: 'done', completedAt: at('2027-01-10') }),
      task({ title: '오늘 끝냄', status: 'done', completedAt: at('2027-01-11') })
    ]
    const draft = draftOf(tasks, [log('2027-01-12'), log('2027-01-06'), log('2027-01-01')], null, '2027-01-11')
    expect(draft.yesterday).toBe('- 기록한 날 끝냄\n- 어제 끝냄')
  })

  it('직전 기록이 없으면 전날 끝낸 일만', () => {
    const tasks = [
      task({ title: '그저께', status: 'done', completedAt: at('2027-01-09') }),
      task({ title: '어제', status: 'done', completedAt: at('2027-01-10') })
    ]
    expect(draftOf(tasks, [], null, '2027-01-11').yesterday).toBe('- 어제')
  })

  it('오늘 할 일: 진행 중인 일, 없으면 할 일 앞에서 3건', () => {
    const todos = ['가', '나', '다', '라'].map((title, i) => task({ id: i, title }))
    expect(draftOf(todos, [], null, '2027-01-11').today).toBe('- 가\n- 나\n- 다')
    expect(draftOf([...todos, task({ title: '하는 중', status: 'doing' })], [], null, '2027-01-11').today).toBe('- 하는 중')
  })

  it('보고 있는 스프린트가 열려 있으면 그 스프린트의 일만, 종료한 스프린트면 모두', () => {
    const tasks = [task({ title: '스프린트 일', status: 'doing', sprintId: 7 }), task({ title: '다른 일', status: 'doing' })]
    expect(draftOf(tasks, [], sprint({}), '2027-01-11').today).toBe('- 스프린트 일')
    expect(draftOf(tasks, [], sprint({ status: 'done' }), '2027-01-11').today).toBe('- 스프린트 일\n- 다른 일')
  })

  it('막히는 점: 기한이 지난 일', () => {
    const tasks = [
      task({ title: '밀린 일', dueDate: '2027-01-08' }),
      task({ title: '오늘까지', dueDate: '2027-01-11' }),
      task({ title: '끝낸 일', dueDate: '2027-01-08', status: 'done' })
    ]
    expect(draftOf(tasks, [], null, '2027-01-11').blockers).toBe('- 밀린 일 (기한 1.8 (금) 지남)')
  })
})

describe('기록 목록', () => {
  it('한 줄 요약은 오늘 할 일, 어제 한 일, 막히는 점 순으로 처음 있는 것의 첫 줄', () => {
    expect(firstLine(log('2027-01-11', { today: '첫 줄\n둘째 줄', yesterday: '어제' }))).toBe('첫 줄')
    expect(firstLine(log('2027-01-11', { blockers: '막힘' }))).toBe('막힘')
    expect(firstLine(log('2027-01-11'))).toBe('')
  })

  it('저장한 기록은 날짜순으로 들어가고 같은 날짜는 바뀐다', () => {
    const logs = [log('2027-01-12', { id: 3 }), log('2027-01-10', { id: 1 })]
    expect(withLog(logs, log('2027-01-11', { id: 2 })).map((l) => l.id)).toEqual([3, 2, 1])
    expect(withLog(logs, log('2027-01-10', { id: 1, today: '고침' }))[1].today).toBe('고침')
  })

  it('홈에는 오늘 기록, 없으면 가장 최근 기록', () => {
    const logs = [log('2027-01-12', { id: 3 }), log('2027-01-10', { id: 1 })]
    expect(latestLog(logs, '2027-01-10')?.id).toBe(1)
    expect(latestLog(logs, '2027-01-11')?.id).toBe(3)
    expect(latestLog([], '2027-01-11')).toBeNull()
  })
})
