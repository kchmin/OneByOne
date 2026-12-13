import type { AudioSource } from '@/shared/types'

/**
 * 녹음할 소리와 마이크. 브라우저(PC)마다 다른 값이라 서버가 아니라 이 브라우저에 저장한다.
 * (기존 앱의 설정 audioSource, micDeviceId)
 */
export type RecordingPrefs = {
  /** mic: 마이크, both: 마이크 + PC 소리, system: PC에서 재생되는 소리만 */
  audioSource: AudioSource
  /** 비어 있으면 기본 마이크 */
  micDeviceId: string
}

const KEY = 'onebyone-recording'
const SOURCES: AudioSource[] = ['mic', 'both', 'system']

export function getRecordingPrefs(): RecordingPrefs {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) ?? '{}') as Partial<RecordingPrefs>
    return {
      audioSource: SOURCES.includes(saved.audioSource as AudioSource) ? (saved.audioSource as AudioSource) : 'mic',
      micDeviceId: typeof saved.micDeviceId === 'string' ? saved.micDeviceId : ''
    }
  } catch {
    return { audioSource: 'mic', micDeviceId: '' }
  }
}

export function saveRecordingPrefs(prefs: RecordingPrefs): void {
  localStorage.setItem(KEY, JSON.stringify(prefs))
}
