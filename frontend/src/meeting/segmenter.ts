export const SAMPLE_RATE = 16000
/** 30ms 단위로 음성 여부를 판단한다. */
const FRAME = 480

/**
 * 기존 앱의 shared/segmenter.ts를 그대로 옮겼다.
 * 마이크 입력을 말소리 단위로 잘라 낸다.
 * 말이 끊기면(0.6초 무음) 그 구간을 바로 음성 인식으로 보내 실시간에 가깝게 받아 적는다.
 */
export class Segmenter {
  private frame = new Float32Array(FRAME)
  private fill = 0
  private preRoll: Float32Array[] = []
  private current: Float32Array[] | null = null
  private currentStartMs = 0
  private voiced = 0
  private silence = 0
  private run = 0
  private noise = 0.003
  /** 지금까지 받은 샘플 수 (진단용) */
  samples = 0

  /**
   * 시각은 받은 샘플 수가 아니라 녹음 경과 시간(now)으로 잰다.
   * CPU가 바쁠 때 일부 샘플이 빠져도 발언 시각이 녹음 파일과 어긋나지 않는다.
   */
  private now: () => number
  private onSpeech: (startMs: number, endMs: number, pcm: Int16Array) => void
  private onLevel: (rms: number) => void

  constructor(
    now: () => number,
    onSpeech: (startMs: number, endMs: number, pcm: Int16Array) => void,
    onLevel: (rms: number) => void
  ) {
    this.now = now
    this.onSpeech = onSpeech
    this.onLevel = onLevel
  }

  push(block: Float32Array): void {
    let offset = 0
    while (offset < block.length) {
      const n = Math.min(FRAME - this.fill, block.length - offset)
      this.frame.set(block.subarray(offset, offset + n), this.fill)
      this.fill += n
      offset += n
      if (this.fill === FRAME) {
        this.fill = 0
        this.samples += FRAME
        this.handleFrame(this.frame.slice())
      }
    }
  }

  private handleFrame(frame: Float32Array): void {
    let sum = 0
    for (let i = 0; i < frame.length; i++) sum += frame[i] * frame[i]
    const rms = Math.sqrt(sum / frame.length)
    this.onLevel(rms)
    const isVoice = rms > Math.max(0.01, this.noise * 3.5)

    if (!this.current) {
      if (!isVoice) this.noise = this.noise * 0.95 + rms * 0.05
      this.preRoll.push(frame)
      if (this.preRoll.length > 10) this.preRoll.shift()
      this.run = isVoice ? this.run + 1 : 0
      if (this.run >= 3) {
        this.current = this.preRoll
        this.preRoll = []
        this.currentStartMs = Math.max(0, this.now() - (this.current.length * FRAME * 1000) / SAMPLE_RATE)
        this.voiced = this.run
        this.silence = 0
        this.run = 0
      }
      return
    }

    this.current.push(frame)
    // 계속 시끄러운 환경이면 기준을 천천히 올려 한 구간이 끝없이 이어지지 않게 한다.
    this.noise = this.noise * 0.999 + rms * 0.001
    if (isVoice) {
      this.voiced++
      this.silence = 0
    } else {
      this.silence++
    }
    const seconds = (this.current.length * FRAME) / SAMPLE_RATE
    if ((this.silence >= 20 && seconds >= 1) || (seconds >= 12 && this.silence >= 7) || seconds >= 25) this.flush()
  }

  flush(): void {
    const frames = this.current
    this.current = null
    this.preRoll = []
    this.run = 0
    if (!frames || this.voiced < 8) return
    const pcm = new Int16Array(frames.length * FRAME)
    let o = 0
    for (const f of frames) {
      for (let i = 0; i < f.length; i++) {
        const v = Math.max(-1, Math.min(1, f[i]))
        pcm[o++] = v < 0 ? v * 0x8000 : v * 0x7fff
      }
    }
    this.onSpeech(this.currentStartMs, Math.max(this.currentStartMs, this.now()), pcm)
  }
}
