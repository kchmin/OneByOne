/**
 * 서버가 밀어 주는 소식을 받는다 (SSE, /api/events).
 * 기존 앱의 window.api.onXxx(...)를 대신한다.
 *
 * 연결은 하나만 열어 모든 구독이 함께 쓴다. 첫 구독 때 열고, 구독이 모두 없어지면 닫는다.
 * 끊기면 브라우저가 다시 잇는다. 브라우저가 포기한 경우(서버가 오류로 응답)에는 잠시 뒤 직접 다시 연다.
 * 서버는 10초마다 신호(ping)를 보낸다. 중간 장비가 끊김을 알려 주지 않는 경우가 있어서,
 * 신호가 한동안 오지 않으면 끊긴 것으로 보고 다시 연다.
 */

type Listener = (payload: unknown) => void
type ConnectionListener = (isConnected: boolean) => void

/** 연결 직후 서버가 보내는 이벤트 */
const CONNECTED = 'connected'
/** 브라우저가 다시 잇기를 포기했을 때 직접 다시 열기까지 기다리는 시간 */
const REOPEN_MS = 3000
/** 서버가 주기적으로 보내는 신호 (백엔드 EventHub.PING, 10초마다) */
const PING = 'ping'
/** 이 시간 동안 아무것도 오지 않으면 끊긴 것으로 본다. 서버 신호 주기의 두 배보다 길게 둔다. */
const STALE_MS = 25_000
const WATCH_MS = 5000

const listeners = new Map<string, Set<Listener>>()
const connectionListeners = new Set<ConnectionListener>()
let source: EventSource | null = null
let isConnected = false
let reopenTimer: ReturnType<typeof setTimeout> | null = null
let watchTimer: ReturnType<typeof setInterval> | null = null
let lastActivityAt = 0

function setConnected(next: boolean) {
  isConnected = next
  connectionListeners.forEach((listener) => listener(next))
}

function handleError() {
  setConnected(false)
  // CLOSED면 브라우저가 다시 잇지 않는다 (서버나 프록시가 오류로 응답한 경우).
  if (source?.readyState !== EventSource.CLOSED || reopenTimer) return
  reopenTimer = setTimeout(() => {
    reopenTimer = null
    if (source) open()
  }, REOPEN_MS)
}

function dispatch(type: string, data: string) {
  let payload: unknown = data
  try {
    payload = JSON.parse(data)
  } catch {
    // JSON이 아닌 내용은 글자 그대로 넘긴다.
  }
  listeners.get(type)?.forEach((listener) => listener(payload))
}

function listen(type: string) {
  source?.addEventListener(type, (event) => {
    lastActivityAt = Date.now()
    dispatch(type, (event as MessageEvent<string>).data)
  })
}

/** 신호가 끊겼는지 지켜본다. */
function watch() {
  if (Date.now() - lastActivityAt < STALE_MS) return
  setConnected(false)
  open()
}

function open() {
  source?.close()
  source = new EventSource('/api/events')
  lastActivityAt = Date.now()
  watchTimer ??= setInterval(watch, WATCH_MS)
  source.addEventListener(CONNECTED, () => {
    lastActivityAt = Date.now()
    setConnected(true)
  })
  source.addEventListener(PING, () => {
    lastActivityAt = Date.now()
    if (!isConnected) setConnected(true)
  })
  source.onerror = handleError
  for (const type of listeners.keys()) listen(type)
}

function closeIfIdle() {
  if (listeners.size > 0 || connectionListeners.size > 0) return
  if (reopenTimer) clearTimeout(reopenTimer)
  reopenTimer = null
  if (watchTimer) clearInterval(watchTimer)
  watchTimer = null
  source?.close()
  source = null
  isConnected = false
}

/**
 * 이벤트를 구독한다. 돌려주는 함수를 부르면 구독을 끊는다.
 * 화면을 떠날 때(useEffect의 정리 함수에서) 반드시 끊는다.
 */
export function subscribe<T>(type: string, listener: (payload: T) => void): () => void {
  const isNewType = !listeners.has(type)
  const set = listeners.get(type) ?? new Set<Listener>()
  listeners.set(type, set)
  set.add(listener as Listener)

  if (!source) open()
  else if (isNewType) listen(type)

  return () => {
    set.delete(listener as Listener)
    if (set.size === 0) listeners.delete(type)
    closeIfIdle()
  }
}

/** 실시간 연결이 이어졌는지 끊겼는지를 받는다. 지금 상태로 한 번 바로 불린다. */
export function subscribeConnection(listener: ConnectionListener): () => void {
  connectionListeners.add(listener)
  if (!source) open()
  listener(isConnected)
  return () => {
    connectionListeners.delete(listener)
    closeIfIdle()
  }
}
