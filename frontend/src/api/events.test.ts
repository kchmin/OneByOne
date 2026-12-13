import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

/** 브라우저의 EventSource를 흉내 낸다. */
class FakeEventSource {
  static instances: FakeEventSource[] = []
  static readonly CLOSED = 2
  readyState = 1
  readonly url: string
  readonly handlers = new Map<string, ((event: { data: string }) => void)[]>()
  onerror: (() => void) | null = null
  isClosed = false

  constructor(url: string) {
    this.url = url
    FakeEventSource.instances.push(this)
  }

  addEventListener(type: string, handler: (event: { data: string }) => void) {
    this.handlers.set(type, [...(this.handlers.get(type) ?? []), handler])
  }

  close() {
    this.isClosed = true
  }

  emit(type: string, data: string) {
    this.handlers.get(type)?.forEach((handler) => handler({ data }))
  }
}

const last = () => FakeEventSource.instances[FakeEventSource.instances.length - 1]

beforeEach(() => {
  FakeEventSource.instances = []
  vi.stubGlobal('EventSource', FakeEventSource)
  vi.resetModules()
})

afterEach(() => vi.unstubAllGlobals())

describe('events', () => {
  it('첫 구독 때 /api/events에 연결하고 JSON 내용을 넘겨준다', async () => {
    const { subscribe } = await import('./events')
    const received: unknown[] = []
    subscribe('tasksChanged', (payload) => received.push(payload))

    expect(FakeEventSource.instances).toHaveLength(1)
    expect(last().url).toBe('/api/events')
    last().emit('tasksChanged', '{"id":12}')
    expect(received).toEqual([{ id: 12 }])
  })

  it('구독이 여러 개여도 연결은 하나만 쓴다', async () => {
    const { subscribe } = await import('./events')
    const a = vi.fn()
    const b = vi.fn()
    subscribe('notice', a)
    subscribe('notice', b)
    subscribe('segment', vi.fn())

    expect(FakeEventSource.instances).toHaveLength(1)
    last().emit('notice', '"저장했습니다"')
    expect(a).toHaveBeenCalledWith('저장했습니다')
    expect(b).toHaveBeenCalledWith('저장했습니다')
    expect(a).toHaveBeenCalledTimes(1)
  })

  it('JSON이 아닌 내용은 글자 그대로 넘긴다', async () => {
    const { subscribe } = await import('./events')
    const listener = vi.fn()
    subscribe('notice', listener)
    last().emit('notice', '그냥 글자')
    expect(listener).toHaveBeenCalledWith('그냥 글자')
  })

  it('구독을 끊으면 더 받지 않고, 모두 끊으면 연결을 닫는다', async () => {
    const { subscribe } = await import('./events')
    const listener = vi.fn()
    const other = vi.fn()
    const stop = subscribe('notice', listener)
    const stopOther = subscribe('segment', other)

    stop()
    last().emit('notice', '"x"')
    expect(listener).not.toHaveBeenCalled()
    expect(last().isClosed).toBe(false)

    stopOther()
    expect(last().isClosed).toBe(true)
  })

  it('모두 끊은 뒤 다시 구독하면 새로 연결한다', async () => {
    const { subscribe } = await import('./events')
    subscribe('notice', vi.fn())()
    subscribe('notice', vi.fn())
    expect(FakeEventSource.instances).toHaveLength(2)
  })

  it('브라우저가 다시 잇기를 포기하면 잠시 뒤 직접 다시 연결하고 구독을 이어 간다', async () => {
    vi.useFakeTimers()
    try {
      const { subscribe } = await import('./events')
      const listener = vi.fn()
      subscribe('notice', listener)

      last().readyState = FakeEventSource.CLOSED
      last().onerror?.()
      expect(FakeEventSource.instances).toHaveLength(1)
      vi.advanceTimersByTime(3000)

      expect(FakeEventSource.instances).toHaveLength(2)
      last().emit('notice', '"다시"')
      expect(listener).toHaveBeenCalledWith('다시')
    } finally {
      vi.useRealTimers()
    }
  })

  it('신호가 한동안 오지 않으면 끊긴 것으로 보고 다시 연결한다', async () => {
    vi.useFakeTimers()
    try {
      const { subscribeConnection } = await import('./events')
      const states: boolean[] = []
      subscribeConnection((isConnected) => states.push(isConnected))
      last().emit('connected', '{}')

      // 신호가 계속 오는 동안에는 그대로다.
      for (let i = 0; i < 4; i++) {
        vi.advanceTimersByTime(10_000)
        last().emit('ping', '{}')
      }
      expect(FakeEventSource.instances).toHaveLength(1)
      expect(states).toEqual([false, true])

      // 신호가 끊기면 끊김을 알리고 새로 연결한다.
      vi.advanceTimersByTime(30_000)
      expect(states).toEqual([false, true, false])
      expect(FakeEventSource.instances).toHaveLength(2)
      expect(FakeEventSource.instances[0].isClosed).toBe(true)

      last().emit('connected', '{}')
      expect(states).toEqual([false, true, false, true])
    } finally {
      vi.useRealTimers()
    }
  })

  it('연결됨과 끊김을 알려 준다', async () => {
    const { subscribeConnection } = await import('./events')
    const states: boolean[] = []
    subscribeConnection((isConnected) => states.push(isConnected))

    last().emit('connected', '{}')
    last().onerror?.()
    last().emit('connected', '{}')
    expect(states).toEqual([false, true, false, true])
  })
})
