import { createContext, useContext } from 'react'
import type { CalendarEvent, EventPatch, Sprint, SprintPatch, Task, TaskPatch } from '@/shared/types'

/**
 * 할 일(과 일정, 스프린트)을 한 곳에서 관리한다.
 * 할 일 목록, 칸반, 달력이 모두 이 데이터를 받아 쓰므로 한 화면에서 바꾸면 다른 화면에도 그대로 보인다.
 * 기존 앱의 workStore.ts(useWork)를 대신한다.
 */
export interface Work {
  tasks: Task[]
  events: CalendarEvent[]
  sprints: Sprint[]
  /** 처음 읽어 오기를 마쳤는지 */
  isLoaded: boolean
  reload: () => Promise<void>
  addTask: (patch: TaskPatch) => Promise<Task | null>
  patchTask: (id: number, patch: TaskPatch) => Promise<void>
  removeTask: (id: number) => Promise<void>
  /** 할 일을 메모판에 메모지로 붙인다. 붙인 뒤에는 메모지와 할 일의 내용이 함께 바뀐다. */
  taskToMemo: (id: number) => Promise<void>
  addEvent: (patch: EventPatch) => Promise<void>
  patchEvent: (id: number, patch: EventPatch) => Promise<void>
  removeEvent: (id: number) => Promise<void>
  addSprint: (patch: SprintPatch) => Promise<Sprint | null>
  patchSprint: (id: number, patch: SprintPatch) => Promise<Sprint | null>
  /** 스프린트를 지운다. 들어 있던 할 일은 백로그로 돌아간다. */
  removeSprint: (id: number) => Promise<void>
  /** 스프린트를 종료한다. 백로그로 돌아간 할 일의 수를 돌려준다. 실패하면 null */
  completeSprint: (id: number) => Promise<number | null>
}

export const WorkContext = createContext<Work | null>(null)

export function useWork(): Work {
  const work = useContext(WorkContext)
  if (!work) throw new Error('WorkProvider 안에서만 쓸 수 있습니다.')
  return work
}

/** 포인트를 입력하지 않은 할 일은 1로 계산한다. */
export const pointsOf = (task: Task): number => task.points ?? 1

export const SPRINT_STATUS_LABEL = { planned: '예정', active: '진행 중', done: '종료' } as const

export const STATUS_LABEL = { todo: '할 일', doing: '진행 중', done: '완료' } as const
