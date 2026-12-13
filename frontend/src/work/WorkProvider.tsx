import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { toast } from 'sonner'
import { api, ApiError } from '@/api'
import { subscribe } from '@/api/events'
import type { Sprint, Task, TaskPatch } from '@/shared/types'
import { WorkContext, type Work } from './WorkContext'

const errorMessage = (error: unknown) => (error instanceof ApiError ? error.message : '알 수 없는 오류가 났습니다.')

/** 다른 화면(다른 탭)에서 바뀐 것을 다시 읽기까지 기다리는 시간. 잇달아 오는 알림을 한 번으로 묶는다. */
const RELOAD_DELAY_MS = 300

export function WorkProvider({ children }: { children: ReactNode }) {
  const [tasks, setTasks] = useState<Task[]>([])
  const [sprints] = useState<Sprint[]>([])
  const [isLoaded, setIsLoaded] = useState(false)

  const reload = useCallback(async () => {
    try {
      setTasks(await api.listTasks())
      setIsLoaded(true)
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }, [])

  useEffect(() => {
    void reload()
  }, [reload])

  // 다른 탭이나 서버 쪽에서 할 일이 바뀌면 다시 읽는다.
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined
    const unsubscribe = subscribe('tasksChanged', () => {
      clearTimeout(timer)
      timer = setTimeout(() => void reload(), RELOAD_DELAY_MS)
    })
    return () => {
      clearTimeout(timer)
      unsubscribe()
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

  const work = useMemo<Work>(
    () => ({ tasks, sprints, isLoaded, reload, addTask, patchTask, removeTask }),
    [tasks, sprints, isLoaded, reload, addTask, patchTask, removeTask]
  )

  return <WorkContext.Provider value={work}>{children}</WorkContext.Provider>
}
