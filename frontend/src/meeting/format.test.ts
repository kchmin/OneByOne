import { describe, expect, it } from 'vitest'
import type { MeetingSummary } from '@/shared/types'
import { defaultTitle, formatClock, meetingMeta, parseNames, speakerLabel } from './format'

const summary = (patch: Partial<MeetingSummary>) => ({ status: 'done', hasAudio: false, attendeeCount: 0, ...patch }) as MeetingSummary

describe('회의 표시', () => {
  it('녹음에서의 위치', () => {
    expect(formatClock(0)).toBe('00:00')
    expect(formatClock(65_900)).toBe('01:05')
    expect(formatClock(3_805_000)).toBe('1:03:25')
    expect(formatClock(-5)).toBe('00:00')
  })

  it('목록의 녹음 상태와 참석 인원', () => {
    expect(meetingMeta(summary({ status: 'draft' }))).toBe('녹음 전')
    expect(meetingMeta(summary({ hasAudio: true, attendeeCount: 3 }))).toBe('녹음 있음 · 참석 3명')
    expect(meetingMeta(summary({ status: 'recording', hasAudio: true }))).toBe('녹음 중')
  })

  it('발언자 이름이 없으면 번호로', () => {
    expect(speakerLabel({ speakerNames: { 2: '이두리' } }, 2)).toBe('이두리')
    expect(speakerLabel({ speakerNames: {} }, 1)).toBe('화자 1')
  })

  it('참석자 이름: 쉼표·줄바꿈으로 나누고, 이미 있는 이름과 겹치는 이름은 뺀다', () => {
    expect(parseNames('김하나, 이두리，박세나\n김하나', ['이두리'])).toEqual(['김하나', '박세나'])
    expect(parseNames('  ', [])).toEqual([])
  })

  it('새 회의의 제목', () => expect(defaultTitle(new Date(2026, 11, 13))).toBe('12월 13일 회의'))
})
