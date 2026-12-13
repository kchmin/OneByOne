import { useEffect, useState } from 'react'
import { api, ApiError, type Health } from '@/api'

type State = { kind: 'loading' } | { kind: 'ok'; health: Health } | { kind: 'error'; message: string }

/** 서버와 연결되는지 보여 주는 화면. 화면 틀(#5)이 생기기 전까지 첫 화면으로 쓴다. */
export function StatusPage() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    let ignore = false
    api
      .health()
      .then((health) => !ignore && setState({ kind: 'ok', health }))
      .catch((error: unknown) => {
        if (ignore) return
        setState({ kind: 'error', message: error instanceof ApiError ? error.message : '알 수 없는 오류' })
      })
    return () => {
      ignore = true
    }
  }, [])

  return (
    <main>
      <h1>OneByOne</h1>
      {state.kind === 'loading' && <p>서버 확인 중…</p>}
      {state.kind === 'ok' && <p>서버 연결됨 ({new Date(state.health.time).toLocaleString()})</p>}
      {state.kind === 'error' && <p role="alert">서버 연결 실패: {state.message}</p>}
    </main>
  )
}
