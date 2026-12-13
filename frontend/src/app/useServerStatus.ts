import { useEffect, useState } from 'react'
import { subscribeConnection } from '@/api/events'

export type ServerStatus = 'checking' | 'ok' | 'down'

/** 서버와의 실시간 연결이 이어져 있는지 알려 준다. */
export function useServerStatus(): ServerStatus {
  const [status, setStatus] = useState<ServerStatus>('checking')

  useEffect(() => {
    // 구독하자마자 지금 상태로 한 번 불린다. 아직 연결 전이면 '확인 중'으로 둔다.
    let isInitial = true
    const stop = subscribeConnection((isConnected) => {
      if (isInitial && !isConnected) return
      setStatus(isConnected ? 'ok' : 'down')
    })
    isInitial = false
    return stop
  }, [])

  return status
}
