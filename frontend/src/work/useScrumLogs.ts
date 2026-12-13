import { useCallback, useEffect, useState, type Dispatch, type SetStateAction } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import type { ScrumLog } from '@/shared/types'

/** 데일리 스크럼 기록 (최근 날짜부터). 다른 탭에서 저장하거나 지운 것도 따라온다. */
export function useScrumLogs(): [ScrumLog[], Dispatch<SetStateAction<ScrumLog[]>>] {
  const [logs, setLogs] = useState<ScrumLog[]>([])

  const reload = useCallback(async () => {
    try {
      setLogs(await api.listScrumLogs())
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }, [])

  useEffect(() => {
    const timer = setTimeout(() => void reload(), 0)
    const unsubscribe = subscribe('scrumLogsChanged', () => void reload())
    return () => {
      clearTimeout(timer)
      unsubscribe()
    }
  }, [reload])

  return [logs, setLogs]
}
