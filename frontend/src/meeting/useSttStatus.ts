import { useEffect, useState } from 'react'
import { api } from '@/api'
import { subscribe } from '@/api/events'
import type { SystemStatus } from '@/shared/types'

type SttStatus = SystemStatus['stt']

/** 음성 인식 엔진의 상태. 바뀌면 서버가 알려 준다. */
export function useSttStatus(): SttStatus {
  const [status, setStatus] = useState<SttStatus>({ state: 'stopped' })
  useEffect(() => {
    let ignore = false
    api.status().then(
      (system) => !ignore && setStatus(system.stt),
      () => undefined
    )
    const unsubscribe = subscribe<SttStatus>('sttState', setStatus)
    return () => {
      ignore = true
      unsubscribe()
    }
  }, [])
  return status
}
