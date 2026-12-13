import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { toast } from 'sonner'
import { memoColumns } from '@/memo/memoBoard'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import type { CalendarEvent, EventPatch, Sprint, Task, TaskPatch } from '@/shared/types'
import { WorkContext, type Work } from './WorkContext'

/** 다른 화면(다른 탭)에서 바뀐 것을 다시 읽기까지 기다리는 시간. 잇달아 오는 알림을 한 번으로 묶는다. */
const RELOAD_DELAY_MS = 300

export function WorkProvider({ children }: { children: ReactNode }) {
  const [tasks, setTasks] = useState<Task[]>([])
  const [events, setEvents] = useState<CalendarEvent[]>([])
  const [sprints] = useState<Sprint[]>([])
  const [isLoaded, setIsLoaded] = useState(false)

  const reload = useCallback(async () => {
    try {
      const [nextTasks, nextEvents] = await Promise.all([api.listTasks(), api.listEvents()])
      setTasks(nextTasks)
      setEvents(nextEvents)
      setIsLoaded(true)
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }, [])

  useEffect(() => {
    void reload()
  }, [reload])

  // 다른 탭이나 서버 쪽에서 할 일이나 일정이 바뀌면 다시 읽는다.
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined
    const handleChanged = () => {
      clearTimeout(timer)
      timer = setTimeout(() => void reload(), RELOAD_DELAY_MS)
    }
    const unsubscribes = [subscribe('tasksChanged', handleChanged), subscribe('eventsChanged', handleChanged)]
    return () => {
      clearTimeout(timer)
      unsubscribes.forEach((unsubscribe) => unsubscribe())
    }
  }, [reload])

  /** 실패하면 알리고, 화면을 서버의 상태로 되돌린다. */
  const run = useCallback(
    async <T,>(action: () => Promise<T>): Promise<T | null> => {
      try {
        return await action()
      } catch (error) {
        toast.error(errorMessage(error))
        void reload()
        return null
      }
    },
    [reload]
  )

  const addTask = useCallback(
    async (patch: TaskPatch) => {
      const task = await run(() => api.createTask(patch))
      if (task) setTasks((list) => (list.some((t) => t.id === task.id) ? list : [...list, task]))
      return task
    },
    [run]
  )

  const patchTask = useCallback(
    async (id: number, patch: TaskPatch) => {
      // 끌어서 옮길 때 화면이 바로 따라오도록 먼저 반영한다.
      setTasks((list) => list.map((t) => (t.id === id ? { ...t, ...patch } : t)))
      const task = await run(() => api.updateTask(id, patch))
      if (task) setTasks((list) => list.map((t) => (t.id === id ? task : t)))
    },
    [run]
  )

  const removeTask = useCallback(
    async (id: number) => {
      setTasks((list) => list.filter((t) => t.id !== id))
      await run(() => api.deleteTask(id))
    },
    [run]
  )

  const taskToMemo = useCallback(
    async (id: number) => {
      // 메모판이 열려 있지 않을 때는 창 폭에서 옆 메뉴와 여백을 뺀 폭으로 어림한다.
      const memo = await run(() => api.taskToMemo(id, memoColumns(window.innerWidth - 256 - 48)))
      if (memo) {
        setTasks((list) => list.map((t) => (t.id === id ? { ...t, memoId: memo.id } : t)))
        toast.success('메모판에 메모지로 붙였습니다.')
      }
    },
    [run]
  )

  const addEvent = useCallback(
    async (patch: EventPatch) => {
      const event = await run(() => api.createEvent(patch))
      if (event) setEvents((list) => (list.some((e) => e.id === event.id) ? list : [...list, event]))
    },
    [run]
  )

  const patchEvent = useCallback(
    async (id: number, patch: EventPatch) => {
      setEvents((list) => list.map((e) => (e.id === id ? { ...e, ...patch } : e)))
      const event = await run(() => api.updateEvent(id, patch))
      if (event) setEvents((list) => list.map((e) => (e.id === id ? event : e)))
    },
    [run]
  )

  const removeEvent = useCallback(
    async (id: number) => {
      setEvents((list) => list.filter((e) => e.id !== id))
      await run(() => api.deleteEvent(id))
    },
    [run]
  )

  const work = useMemo<Work>(
    () => ({ tasks, events, sprints, isLoaded, reload, addTask, patchTask, removeTask, taskToMemo, addEvent, patchEvent, removeEvent }),
    [tasks, events, sprints, isLoaded, reload, addTask, patchTask, removeTask, taskToMemo, addEvent, patchEvent, removeEvent]
  )

  return <WorkContext.Provider value={work}>{children}</WorkContext.Provider>
}
