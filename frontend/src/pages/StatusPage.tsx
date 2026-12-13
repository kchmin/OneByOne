import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api, ApiError, type Health } from '@/api'
import { ThemeToggle } from '@/components/ThemeToggle'
import { Badge } from '@/components/ui/badge'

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
    <main className="mx-auto flex max-w-xl flex-col gap-6 p-6">
      <header className="flex items-center justify-between">
        <h1>OneByOne</h1>
        <ThemeToggle />
      </header>
      <section className="flex flex-col gap-3 rounded-lg border bg-card p-6">
        <h3>서버 상태</h3>
        {state.kind === 'loading' && <p className="text-muted-foreground">서버 확인 중…</p>}
        {state.kind === 'ok' && (
          <p className="flex items-center gap-2">
            <Badge variant="secondary" className="text-success">연결됨</Badge>
            <span className="text-muted-foreground">{new Date(state.health.time).toLocaleString()}</span>
          </p>
        )}
        {state.kind === 'error' && (
          <p role="alert" className="text-destructive">서버 연결 실패: {state.message}</p>
        )}
      </section>
      <Link to="/design" className="text-primary underline-offset-4 hover:underline">
        디자인 확인 화면
      </Link>
    </main>
  )
}
