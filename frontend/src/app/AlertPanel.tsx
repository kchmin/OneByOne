import { Bell } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe, subscribeConnection } from '@/api/events'
import { PriorityDot } from '@/components/Priority'
import { Button } from '@/components/ui/button'
import { formatTime, rangeLabel } from '@/lib/dates'
import type { TaskAlert } from '@/shared/types'
import { TaskDialog } from '@/work/TaskDialog'
import { useWork } from '@/work/WorkContext'

const canNotify = typeof Notification !== 'undefined'

/**
 * 할 일의 알림 시각이 되면 화면 오른쪽 아래에 뜨는 알림. 확인을 누를 때까지 남는다.
 * 기존 앱은 다른 프로그램 위에 따로 창을 띄웠다. 웹에서는 그렇게 할 수 없어서 화면 안에 띄우고,
 * 브라우저 알림을 허용하면 다른 탭이나 프로그램을 보고 있을 때도 알려 준다.
 */
export function AlertPanel() {
  const work = useWork()
  const [alerts, setAlerts] = useState<TaskAlert[]>([])
  const [permission, setPermission] = useState(() => (canNotify ? Notification.permission : 'denied'))
  const [openTaskId, setOpenTaskId] = useState<number | null>(null)
  /** 이미 알려 준 알림. 같은 알림으로 브라우저 알림을 두 번 띄우지 않는다. */
  const known = useRef<Set<number> | null>(null)

  const handleAlerts = useCallback((next: TaskAlert[]) => {
    const fresh = known.current ? next.filter((alert) => !known.current?.has(alert.id)) : []
    known.current = new Set(next.map((alert) => alert.id))
    setAlerts(next)
    if (canNotify && Notification.permission === 'granted') {
      for (const alert of fresh) {
        const notification = new Notification('할 일 알림', { body: alert.title, tag: `onebyone-task-${alert.id}` })
        notification.onclick = () => {
          window.focus()
          notification.close()
        }
      }
    }
  }, [])

  useEffect(() => {
    const unsubscribe = subscribe<TaskAlert[]>('alerts', handleAlerts)
    // 처음 열 때와, 끊겼던 연결이 다시 이어질 때 떠 있는 알림을 읽는다.
    const unsubscribeConnection = subscribeConnection((isConnected) => {
      if (isConnected) void api.listAlerts().then(handleAlerts).catch(() => {})
    })
    return () => {
      unsubscribe()
      unsubscribeConnection()
    }
  }, [handleAlerts])

  /** 누르자마자 목록에서 빼고 서버에 알린다. 실패하면 서버의 목록으로 되돌린다. */
  const run = (id: number | null, action: () => Promise<void>) => {
    setAlerts((list) => (id === null ? [] : list.filter((alert) => alert.id !== id)))
    action().catch((cause: unknown) => {
      toast.error(errorMessage(cause))
      void api.listAlerts().then(handleAlerts).catch(() => {})
    })
  }

  const openTask = work.tasks.find((task) => task.id === openTaskId) ?? null

  return (
    <>
      {alerts.length > 0 && (
        <section
          aria-label="할 일 알림"
          className="fixed right-4 bottom-4 z-40 flex max-h-[calc(100svh-2rem)] w-[380px] max-w-[calc(100vw-2rem)] flex-col overflow-hidden rounded-xl border bg-popover text-popover-foreground shadow-lg"
        >
          <header className="flex items-center gap-2 border-b px-3 py-2">
            <Bell className="size-4 shrink-0 text-primary" aria-hidden />
            <h2 className="text-sm font-semibold">할 일 알림</h2>
            <span className="min-w-0 truncate text-xs text-muted-foreground">
              {alerts.length}건 · 완료할 때까지 30분마다 다시 알립니다
            </span>
            {alerts.length > 1 && (
              <Button variant="link" size="xs" className="ml-auto shrink-0 px-0" onClick={() => run(null, () => api.dismissAlert())}>
                모두 확인
              </Button>
            )}
          </header>
          <ul className="flex min-h-0 flex-col overflow-y-auto" aria-live="polite">
            {alerts.map((alert) => (
              <li key={alert.id} data-id={alert.id} className="flex flex-col gap-1.5 border-b px-3 py-2.5 last:border-b-0">
                <div className="flex items-center gap-2 font-medium">
                  <PriorityDot priority={alert.priority} />
                  <span className="min-w-0 break-words">{alert.title}</span>
                </div>
                <div className="text-xs text-muted-foreground">
                  알림 {formatTime(alert.remindAt)}
                  {alert.dueDate &&
                    ` · 기한 ${rangeLabel(null, alert.dueDate).replace(/^~\s*/, '')}${alert.startTime ? ` ${alert.startTime}` : ''}`}
                </div>
                <div className="flex flex-wrap items-center gap-1.5">
                  <Button size="xs" onClick={() => run(alert.id, () => api.dismissAlert(alert.id))}>
                    확인
                  </Button>
                  <Button
                    variant="secondary"
                    size="xs"
                    title="이 할 일을 완료로 표시합니다"
                    onClick={() => run(alert.id, () => api.completeAlert(alert.id))}
                  >
                    완료 처리
                  </Button>
                  <Button
                    variant="secondary"
                    size="xs"
                    title="10분 뒤에 다시 알립니다"
                    onClick={() => run(alert.id, () => api.snoozeAlert(alert.id, 10))}
                  >
                    10분 뒤
                  </Button>
                  <Button
                    variant="secondary"
                    size="xs"
                    title="1시간 뒤에 다시 알립니다"
                    onClick={() => run(alert.id, () => api.snoozeAlert(alert.id, 60))}
                  >
                    1시간 뒤
                  </Button>
                  <Button
                    variant="link"
                    size="xs"
                    className="ml-auto px-0"
                    title="이 할 일을 엽니다"
                    onClick={() => {
                      setOpenTaskId(alert.id)
                      run(alert.id, () => api.dismissAlert(alert.id))
                    }}
                  >
                    열기
                  </Button>
                </div>
              </li>
            ))}
          </ul>
          {canNotify && permission === 'default' && (
            <footer className="flex items-center gap-2 border-t px-3 py-2 text-xs text-muted-foreground">
              <span className="min-w-0">다른 탭이나 프로그램을 보고 있을 때도 알림을 받으려면</span>
              <Button
                variant="secondary"
                size="xs"
                className="ml-auto shrink-0"
                onClick={() => void Notification.requestPermission().then(setPermission)}
              >
                브라우저 알림 켜기
              </Button>
            </footer>
          )}
        </section>
      )}
      {openTask && (
        <TaskDialog
          key={openTask.id}
          task={openTask}
          sprints={work.sprints}
          onSave={(patch) => void work.patchTask(openTask.id, patch)}
          onDelete={() => void work.removeTask(openTask.id)}
          onClose={() => setOpenTaskId(null)}
        />
      )}
    </>
  )
}
