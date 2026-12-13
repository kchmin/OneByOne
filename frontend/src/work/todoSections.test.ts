import { describe, expect, it } from 'vitest'
import type { Task } from '@/shared/types'
import { allTags, todoSections } from './todoSections'

let nextId = 1
function task(patch: Partial<Task>): Task {
  return {
    id: nextId++,
    title: '일',
    notes: '',
    status: 'todo',
    priority: 0,
    startDate: null,
    dueDate: null,
    startTime: null,
    endTime: null,
    remindAt: null,
    position: nextId,
    assignee: '',
    meetingId: null,
    meetingTitle: null,
    memoId: null,
    sprintId: null,
    points: null,
    tags: [],
    checklist: [],
    createdAt: '2026-12-01T00:00:00Z',
    completedAt: null,
    ...patch
  }
}

const NOW = '2026-12-13'
const titles = (tasks: Task[]) => tasks.map((t) => t.title)

describe('todoSections', () => {
  const tasks = [
    task({ title: '지남', dueDate: '2026-12-10' }),
    task({ title: '오늘 기한', dueDate: NOW }),
    task({ title: '진행 중인 기간', startDate: '2026-12-11', dueDate: '2026-12-20' }),
    task({ title: '예정', dueDate: '2026-12-25' }),
    task({ title: '기간 없음' }),
    task({ title: '먼저 끝냄', status: 'done', completedAt: '2026-12-11T00:00:00Z' }),
    task({ title: '나중에 끝냄', status: 'done', completedAt: '2026-12-12T00:00:00Z', dueDate: '2026-12-01' })
  ]

  it('해야 할 일은 기한 지남, 오늘, 예정, 기간 없음으로 나뉘고 완료는 빠진다', () => {
    const sections = todoSections(tasks, 'open', NOW, null)
    expect(sections.map((s) => s.name)).toEqual(['기한 지남', '오늘', '예정', '기간 없음'])
    expect(titles(sections[0].tasks)).toEqual(['지남'])
    expect(titles(sections[1].tasks)).toEqual(['오늘 기한', '진행 중인 기간'])
    expect(titles(sections[2].tasks)).toEqual(['예정'])
  })

  it('오늘은 기한이 지난 일과 오늘 할 일을 한 묶음으로 보여 준다', () => {
    const [section] = todoSections(tasks, 'today', NOW, null)
    expect(section.name).toBe('오늘 할 일')
    expect(titles(section.tasks)).toEqual(['지남', '오늘 기한', '진행 중인 기간'])
  })

  it('완료는 최근에 끝낸 것이 위에 오고, 전체에는 완료 묶음이 붙는다', () => {
    expect(titles(todoSections(tasks, 'done', NOW, null)[0].tasks)).toEqual(['나중에 끝냄', '먼저 끝냄'])
    expect(todoSections(tasks, 'all', NOW, null).map((s) => s.name)).toContain('완료')
  })

  it('비어 있는 묶음은 보여 주지 않는다', () => {
    expect(todoSections([task({ title: '하나' })], 'open', NOW, null).map((s) => s.name)).toEqual(['기간 없음'])
    expect(todoSections([], 'open', NOW, null)).toEqual([])
  })

  it('같은 날짜면 중요한 것이 먼저, 그다음은 놓인 순서', () => {
    const same = [
      task({ title: '보통', dueDate: NOW, position: 1 }),
      task({ title: '낮음', dueDate: NOW, priority: -1, position: 2 }),
      task({ title: '높음', dueDate: NOW, priority: 2, position: 3 })
    ]
    expect(titles(todoSections(same, 'open', NOW, null)[0].tasks)).toEqual(['높음', '보통', '낮음'])
  })

  it('태그를 고르면 그 태그가 붙은 것만 남는다', () => {
    const tagged = [task({ title: '가', tags: ['웹', '고객사'] }), task({ title: '나', tags: ['내부'] })]
    expect(titles(todoSections(tagged, 'open', NOW, '웹')[0].tasks)).toEqual(['가'])
    expect(allTags(tagged)).toEqual(['고객사', '내부', '웹'])
  })
})
