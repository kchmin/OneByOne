import fixWebmDuration from 'fix-webm-duration'
import { api, errorMessage } from '@/api'
import { ApiError } from '@/api/http'
import type { Meeting } from '@/shared/types'
import type { RecordingPrefs } from './recordingPrefs'
import { SAMPLE_RATE, Segmenter } from './segmenter'

/*
 * 브라우저에서 회의를 녹음한다. 기존 앱의 recorder.ts를 옮긴 것이다.
 * 소리는 2초마다 서버로 보내 파일에 쓰고, 말이 끊길 때마다 그 구간을 보내 받아 적는다.
 * 녹음 상태는 화면 어디서나 볼 수 있게 여기에 둔다(useSyncExternalStore로 읽는다).
 */

const WORKLET_SOURCE = `
class PcmTap extends AudioWorkletProcessor {
  process(inputs) {
    const channel = inputs[0] && inputs[0][0]
    if (channel) this.port.postMessage(channel.slice(0))
    return true
  }
}
registerProcessor('pcm-tap', PcmTap)
`

/** 일시정지 중에도 서버에 "아직 녹음 중"이라고 알리는 간격. 서버는 45초 동안 소식이 없으면 녹음을 마무리한다. */
const KEEPALIVE_MS = 10_000

export type RecPhase = 'idle' | 'starting' | 'recording' | 'paused' | 'stopping'

export interface RecState {
  meetingId: number | null
  phase: RecPhase
  elapsedMs: number
  level: number
  error: string | null
}

let state: RecState = { meetingId: null, phase: 'idle', elapsedMs: 0, level: 0, error: null }
const listeners = new Set<() => void>()

function set(patch: Partial<RecState>): void {
  state = { ...state, ...patch }
  listeners.forEach((listener) => listener())
}

export function subscribeRec(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function getRecState(): RecState {
  return state
}

/** 기기 샘플레이트(보통 48kHz)의 소리를 음성 인식용 16kHz로 낮춘다. 저역 통과 필터를 거친 입력을 받는다. */
class Resampler {
  private pos = 0
  private last = 0
  private ratio: number

  constructor(ratio: number) {
    this.ratio = ratio
  }

  process(input: Float32Array): Float32Array {
    if (this.ratio === 1) return input
    // 이전 블록의 마지막 샘플을 맨 앞에 붙인 것으로 보고 선형 보간한다.
    const out = new Float32Array(Math.ceil((input.length - this.pos) / this.ratio) + 1)
    let n = 0
    let pos = this.pos
    for (;;) {
      const i = Math.floor(pos)
      if (i + 1 > input.length) break
      const a = i === 0 ? this.last : input[i - 1]
      const frac = pos - i
      out[n++] = a + (input[i] - a) * frac
      pos += this.ratio
    }
    this.pos = pos - input.length
    this.last = input[input.length - 1]
    return out.subarray(0, n)
  }
}

/** PC에서 재생되는 소리(화상회의, 동영상 등)를 가져온다. 브라우저가 화면 공유 창을 띄우고, 거기서 소리 공유를 켜야 한다. */
async function systemAudioStream(): Promise<MediaStream> {
  const display = await navigator.mediaDevices.getDisplayMedia({ video: true, audio: true })
  // 화면 영상은 쓰지 않는다.
  display.getVideoTracks().forEach((track) => track.stop())
  const audio = display.getAudioTracks()
  if (!audio.length) {
    throw new Error('PC에서 재생되는 소리를 가져오지 못했습니다. 화면 공유 창에서 "시스템 오디오도 공유"를 켜 주세요.')
  }
  return new MediaStream(audio)
}

async function micStream(deviceId: string): Promise<MediaStream> {
  const constraints = (id: string): MediaStreamConstraints => ({
    audio: {
      deviceId: id ? { exact: id } : undefined,
      channelCount: 1,
      echoCancellation: true,
      noiseSuppression: true,
      autoGainControl: true
    }
  })
  try {
    return await navigator.mediaDevices.getUserMedia(constraints(deviceId))
  } catch (cause) {
    // 저장해 둔 마이크가 없어졌으면 기본 마이크로 녹음한다.
    if (!deviceId || (cause as Error).name !== 'OverconstrainedError') throw cause
    return navigator.mediaDevices.getUserMedia(constraints(''))
  }
}

interface Input {
  /**
   * 기기 기본 샘플레이트로 동작한다. 16kHz로 직접 열면 컴퓨터가 바쁠 때
   * 입력의 20~30%가 빠지는 경우가 있어, 낮추는 일은 Resampler가 한다.
   */
  context: AudioContext
  /** 모든 입력이 모이는 지점 */
  bus: AudioNode
  /** 파일로 저장할 소리 (여러 입력이면 하나로 섞은 것) */
  recordStream: MediaStream
  tracks: MediaStreamTrack[]
  release: () => void
}

/** 설정에 따라 마이크, PC 소리, 또는 둘을 섞은 입력을 연다. */
async function openInput(prefs: RecordingPrefs): Promise<Input> {
  if (!navigator.mediaDevices) throw new Error('이 주소에서는 녹음할 수 없습니다. localhost나 HTTPS로 접속해 주세요.')
  const raw: MediaStream[] = []
  const stopRaw = (): void => raw.forEach((stream) => stream.getTracks().forEach((track) => track.stop()))
  try {
    if (prefs.audioSource !== 'system') raw.push(await micStream(prefs.micDeviceId))
    if (prefs.audioSource !== 'mic') raw.push(await systemAudioStream())
  } catch (cause) {
    stopRaw()
    throw cause
  }
  const context = new AudioContext()
  const bus = context.createGain()
  for (const stream of raw) context.createMediaStreamSource(stream).connect(bus)
  let recordStream = raw[0]
  if (raw.length > 1) {
    const mixed = context.createMediaStreamDestination()
    bus.connect(mixed)
    recordStream = mixed.stream
  }
  return {
    context,
    bus,
    recordStream,
    tracks: raw.flatMap((stream) => stream.getAudioTracks()),
    release: () => {
      stopRaw()
      void context.close()
    }
  }
}

interface Active {
  meetingId: number
  input: Input
  recorder: MediaRecorder
  segmenter: Segmenter
  chunks: Blob[]
  /** 소리 조각을 보낸 순서대로 하나씩 올린다. */
  uploads: Promise<void>
  /** 올리고 있는 말 조각. 녹음을 끝내기 전에 다 올라갈 때까지 기다린다. */
  speeches: Set<Promise<void>>
  keepalive: ReturnType<typeof setInterval>
  paused: boolean
  /** 일시정지 구간을 뺀 녹음 경과 시간 계산용 */
  clockBase: number
  clockAccum: number
}

function elapsedMs(a: Active): number {
  return a.clockAccum + (a.paused ? 0 : performance.now() - a.clockBase)
}

let active: Active | null = null
let stopping: Promise<Meeting | null> | null = null

/** 권한을 거절했거나 마이크가 없을 때 브라우저가 주는 오류를 읽을 수 있는 말로 바꾼다. */
function startError(cause: unknown): string {
  if (cause instanceof ApiError) return errorMessage(cause)
  const error = cause as Error
  if (error.name === 'NotFoundError') return '사용할 수 있는 마이크가 없습니다.'
  if (error.name === 'NotAllowedError') return '마이크(또는 화면 공유) 사용을 허용해야 녹음할 수 있습니다.'
  return error.message || String(cause)
}

export async function startRecording(meetingId: number, prefs: RecordingPrefs): Promise<void> {
  if (active || state.phase !== 'idle') throw new Error('이미 녹음 중입니다.')
  set({ meetingId, phase: 'starting', elapsedMs: 0, level: 0, error: null })
  let opened: Input | null = null
  try {
    opened = await openInput(prefs)
    const context = opened.context
    const moduleUrl = URL.createObjectURL(new Blob([WORKLET_SOURCE], { type: 'application/javascript' }))
    try {
      await context.audioWorklet.addModule(moduleUrl)
    } finally {
      URL.revokeObjectURL(moduleUrl)
    }
    // 16kHz로 낮추기 전에 높은 주파수를 걸러 낸다.
    const lowpass1 = new BiquadFilterNode(context, { type: 'lowpass', frequency: 6800, Q: 0.54 })
    const lowpass2 = new BiquadFilterNode(context, { type: 'lowpass', frequency: 6800, Q: 1.31 })
    // 스테레오 입력(PC 소리)도 한 채널로 합쳐서 받는다.
    const tap = new AudioWorkletNode(context, 'pcm-tap', { channelCount: 1, channelCountMode: 'explicit' })
    const mute = context.createGain()
    mute.gain.value = 0
    opened.bus.connect(lowpass1).connect(lowpass2).connect(tap)
    tap.connect(mute).connect(context.destination)
    const resampler = new Resampler(context.sampleRate / SAMPLE_RATE)

    await api.recStart(meetingId)

    let lastLevel = 0
    let current: Active | null = null
    const segmenter = new Segmenter(
      () => (current ? elapsedMs(current) : 0),
      (startMs, endMs, pcm) => {
        const session = current
        if (!session) return
        const upload: Promise<void> = api
          .recSpeech(meetingId, startMs, endMs, new Uint8Array(pcm.buffer))
          .catch((cause: unknown) => console.error('말 조각을 보내지 못했습니다:', cause))
          .finally(() => session.speeches.delete(upload))
        session.speeches.add(upload)
      },
      (rms) => {
        const now = performance.now()
        if (now - lastLevel < 100) return
        lastLevel = now
        set({ level: Math.min(1, rms * 6), elapsedMs: current ? elapsedMs(current) : 0 })
      }
    )

    const recorder = new MediaRecorder(opened.recordStream, { mimeType: 'audio/webm;codecs=opus', audioBitsPerSecond: 48_000 })
    const send = (chunk: Uint8Array): void => {
      session.uploads = session.uploads
        .then(() => api.recAudioChunk(meetingId, chunk))
        .catch((cause: unknown) => console.error('녹음한 소리를 보내지 못했습니다:', cause))
    }
    const session: Active = {
      meetingId,
      input: opened,
      recorder,
      segmenter,
      chunks: [],
      uploads: Promise.resolve(),
      speeches: new Set(),
      // 일시정지 중에는 소리 조각이 나오지 않으므로 빈 조각으로 소식을 전한다.
      keepalive: setInterval(() => {
        if (session.paused) send(new Uint8Array(0))
      }, KEEPALIVE_MS),
      paused: false,
      clockBase: performance.now(),
      clockAccum: 0
    }
    recorder.ondataavailable = (event) => {
      if (!event.data.size) return
      session.chunks.push(event.data)
      // 중간에 브라우저가 꺼져도 녹음이 남도록 조각마다 서버에 쓴다.
      session.uploads = session.uploads
        .then(async () => api.recAudioChunk(meetingId, new Uint8Array(await event.data.arrayBuffer())))
        .catch((cause: unknown) => console.error('녹음한 소리를 보내지 못했습니다:', cause))
    }
    tap.port.onmessage = (event: MessageEvent<Float32Array>) => {
      if (!session.paused) segmenter.push(resampler.process(event.data))
    }
    for (const track of opened.tracks) {
      track.addEventListener('ended', () => {
        if (active === session) void stopRecording('소리 입력이 끊겨 녹음을 종료했습니다.').catch(() => undefined)
      })
    }

    session.clockBase = performance.now()
    current = session
    active = session
    recorder.start(2000)
    set({ phase: 'recording' })
  } catch (cause) {
    opened?.release()
    active = null
    const message = startError(cause)
    set({ meetingId: null, phase: 'idle', error: message })
    throw new Error(message, { cause })
  }
}

export function togglePause(): void {
  if (!active) return
  if (active.paused) {
    active.recorder.resume()
    active.clockBase = performance.now()
    active.paused = false
    set({ phase: 'recording' })
  } else {
    active.recorder.pause()
    active.segmenter.flush()
    active.clockAccum = elapsedMs(active)
    active.paused = true
    set({ phase: 'paused', level: 0 })
  }
}

/** @param notice 녹음이 끝난 뒤 알릴 말 (소리 입력이 끊겨 끝낸 경우) */
export function stopRecording(notice: string | null = null): Promise<Meeting | null> {
  if (stopping) return stopping
  const current = active
  if (!current) return Promise.resolve(null)
  set({ phase: 'stopping', level: 0 })
  stopping = (async () => {
    try {
      current.segmenter.flush()
      const durationMs = elapsedMs(current)
      current.clockAccum = durationMs
      current.paused = true
      clearInterval(current.keepalive)
      await new Promise<void>((resolve) => {
        current.recorder.onstop = () => resolve()
        current.recorder.stop()
      })
      await current.uploads
      // 마지막 말 조각이 서버에 닿은 뒤에 끝낸다. (끝내는 요청이 먼저 닿으면 그 말이 빠진다.)
      await Promise.all(current.speeches)
      const received = (current.segmenter.samples / SAMPLE_RATE) * 1000
      if (durationMs - received > 2000) {
        console.warn(`소리 입력 일부가 빠졌습니다: 녹음 ${Math.round(durationMs)}ms 중 ${Math.round(received)}ms 수신`)
      }
      current.input.release()

      let finalAudio: Uint8Array | null = null
      try {
        const blob = new Blob(current.chunks, { type: 'audio/webm' })
        const fixed = await fixWebmDuration(blob, durationMs, { logger: false })
        finalAudio = new Uint8Array(await fixed.arrayBuffer())
      } catch (cause) {
        console.error('녹음 길이 정보 보정 실패:', cause)
      }
      const meeting = await api.recStop(current.meetingId, finalAudio, durationMs)
      set({ meetingId: null, phase: 'idle', elapsedMs: 0, error: notice })
      return meeting
    } catch (cause) {
      clearInterval(current.keepalive)
      current.input.release()
      set({ meetingId: null, phase: 'idle', elapsedMs: 0, error: errorMessage(cause) })
      throw cause
    } finally {
      active = null
      stopping = null
    }
  })()
  return stopping
}

/** 알린 오류를 지운다. */
export function clearRecError(): void {
  if (state.error !== null) set({ error: null })
}
