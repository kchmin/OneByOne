import { describe, expect, it } from 'vitest'
import { SAMPLE_RATE, Segmenter } from './segmenter'

/** seconds 길이의 소리. amplitude가 0이면 무음 */
function tone(seconds: number, amplitude: number): Float32Array {
  const out = new Float32Array(Math.round(seconds * SAMPLE_RATE))
  for (let i = 0; i < out.length; i++) out[i] = amplitude * Math.sin((2 * Math.PI * 220 * i) / SAMPLE_RATE)
  return out
}

/** 소리를 차례로 넣고, 잘라 낸 말 구간을 모은다. 시각은 넣은 샘플 수로 잰다. */
function run(parts: Float32Array[]) {
  const speeches: { startMs: number; endMs: number; seconds: number; peak: number }[] = []
  let fed = 0
  const segmenter = new Segmenter(
    () => (fed / SAMPLE_RATE) * 1000,
    (startMs, endMs, pcm) => speeches.push({ startMs, endMs, seconds: pcm.length / SAMPLE_RATE, peak: pcm.reduce((max, v) => Math.max(max, v), 0) }),
    () => undefined
  )
  for (const part of parts) {
    // 브라우저처럼 작은 덩어리로 나눠 넣는다.
    for (let at = 0; at < part.length; at += 128) {
      const block = part.subarray(at, at + 128)
      fed += block.length
      segmenter.push(block)
    }
  }
  return { speeches, segmenter }
}

describe('말 구간 자르기', () => {
  it('말이 끝나고 0.6초 조용하면 그 구간을 내보낸다 (앞뒤 조금 포함)', () => {
    const { speeches } = run([tone(1, 0), tone(2, 0.3), tone(1, 0)])
    expect(speeches).toHaveLength(1)
    const [speech] = speeches
    // 말은 1초에 시작했다. 시작 직전 0.3초까지 함께 담는다.
    expect(speech.startMs).toBeGreaterThan(650)
    expect(speech.startMs).toBeLessThan(1000)
    expect(speech.endMs).toBeGreaterThan(3500)
    expect(speech.endMs).toBeLessThan(3800)
    expect(speech.seconds).toBeGreaterThan(2.5)
    expect(speech.seconds).toBeLessThan(3.2)
    // 16비트 정수로 바뀐다.
    expect(speech.peak).toBeGreaterThan(0.29 * 0x7fff)
    expect(speech.peak).toBeLessThanOrEqual(0.3 * 0x7fff + 1)
  })

  it('무음만 있으면 아무것도 내보내지 않는다', () => {
    expect(run([tone(5, 0)]).speeches).toHaveLength(0)
    expect(run([tone(5, 0.002)]).speeches).toHaveLength(0)
  })

  it('아주 짧은 소리(0.24초 미만)는 말로 보지 않는다', () => {
    expect(run([tone(1, 0), tone(0.15, 0.3), tone(2, 0)]).speeches).toHaveLength(0)
  })

  it('말과 말 사이가 0.6초 넘게 비면 두 구간으로 나눈다', () => {
    const { speeches } = run([tone(0.5, 0), tone(1.5, 0.3), tone(1, 0), tone(1.5, 0.3), tone(1, 0)])
    expect(speeches).toHaveLength(2)
    expect(speeches[1].startMs).toBeGreaterThan(speeches[0].endMs)
  })

  it('같은 크기의 소리가 계속 이어지면 기준이 올라가 한 구간이 끝없이 길어지지 않는다', () => {
    const { speeches } = run([tone(0.5, 0), tone(60, 0.3)])
    expect(speeches).toHaveLength(1)
    expect(speeches[0].seconds).toBeLessThanOrEqual(25)
  })

  it('크기가 오르내리며 쉬지 않고 이어지는 말은 25초에서 끊는다', () => {
    // 0.3초마다 큰 소리와 작은 소리가 번갈아 나온다 (쉬는 구간은 0.6초보다 짧다).
    const parts = [tone(0.5, 0)]
    for (let i = 0; i < 100; i++) parts.push(tone(0.3, 0.5), tone(0.3, 0.02))
    const { speeches } = run(parts)
    expect(speeches.length).toBeGreaterThanOrEqual(2)
    for (const speech of speeches) expect(speech.seconds).toBeLessThanOrEqual(25)
  })

  it('flush는 말하던 중인 구간을 바로 내보낸다 (일시정지, 종료)', () => {
    const { speeches, segmenter } = run([tone(0.5, 0), tone(2, 0.3)])
    expect(speeches).toHaveLength(0)
    segmenter.flush()
    expect(speeches).toHaveLength(1)
    segmenter.flush()
    expect(speeches).toHaveLength(1)
  })
})
