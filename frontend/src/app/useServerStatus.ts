import { useEffect, useState } from 'react'
import { api } from '@/api'

export type ServerStatus = 'checking' | 'ok' | 'down'

const INTERVAL_MS = 30_000

/** 서버에 닿는지 주기적으로 확인한다. */
export function useServerStatus(): ServerStatus {
  const [status, setStatus] = useState<ServerStatus>('checking')

  useEffect(() => {
    let ignore = false
    const check = () =>
      api
        .health()
        .then(() => !ignore && setStatus('ok'))
        .catch(() => !ignore && setStatus('down'))
    void check()
    const timer = setInterval(check, INTERVAL_MS)
    return () => {
      ignore = true
      clearInterval(timer)
    }
  }, [])

  return status
}
