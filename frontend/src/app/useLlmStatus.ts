import { useEffect, useState } from 'react'
import { api } from '@/api'
import { subscribe } from '@/api/events'
import type { SystemStatus } from '@/shared/types'

type LlmStatus = SystemStatus['llm']

/**
 * 글쓰기 모델의 상태. 아직 읽지 못했으면 null.
 * 설정을 바꾸면 서버가 알려 주므로 다시 읽는다.
 */
export function useLlmStatus(): LlmStatus | null {
  const [status, setStatus] = useState<LlmStatus | null>(null)
  useEffect(() => {
    let ignore = false
    const load = () =>
      api.status().then(
        (system) => !ignore && setStatus(system.llm),
        () => undefined
      )
    void load()
    const unsubscribe = subscribe('configChanged', () => void load())
    return () => {
      ignore = true
      unsubscribe()
    }
  }, [])
  return status
}
