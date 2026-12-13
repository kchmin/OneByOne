import type { Meeting, MeetingSummary } from '@/shared/types'

/** 녹음에서의 위치: "03:25", 한 시간이 넘으면 "1:03:25" */
export function formatClock(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000))
  const h = Math.floor(total / 3600)
  const mm = String(Math.floor((total % 3600) / 60)).padStart(2, '0')
  const ss = String(total % 60).padStart(2, '0')
  return h > 0 ? `${h}:${mm}:${ss}` : `${mm}:${ss}`
}

/** 목록에 적는 녹음 상태와 참석 인원 */
export function meetingMeta(meeting: MeetingSummary): string {
  const audio = meeting.status === 'recording' ? '녹음 중' : meeting.hasAudio ? '녹음 있음' : '녹음 전'
  return meeting.attendeeCount > 0 ? `${audio} · 참석 ${meeting.attendeeCount}명` : audio
}

/** 발언자 번호에 붙인 이름. 없으면 "화자 2" */
export const speakerLabel = (meeting: Pick<Meeting, 'speakerNames'>, speaker: number): string =>
  meeting.speakerNames[speaker] ?? `화자 ${speaker}`

/** 입력란에 적은 글에서 참석자 이름을 꺼낸다. 쉼표나 줄바꿈으로 여러 명을 한 번에 적을 수 있다. */
export function parseNames(raw: string, current: string[]): string[] {
  const names = raw
    .split(/[,，\n]/)
    .map((name) => name.trim())
    .filter((name) => name && !current.includes(name))
  return [...new Set(names)]
}

/** 새 회의의 제목: "12월 13일 회의" */
export const defaultTitle = (now: Date): string => `${now.getMonth() + 1}월 ${now.getDate()}일 회의`

/** 발언자 번호마다 색이 다른 이름표의 클래스. 여덟 가지 색을 돌려 쓴다. (index.css의 .speaker-*) */
export const speakerClass = (speaker: number): string => `speaker speaker-${speaker % 8}`
