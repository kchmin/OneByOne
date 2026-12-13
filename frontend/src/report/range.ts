import { addDays, ymd } from '@/lib/dates'

// 보고서의 기간과 제목. 기존 앱의 ReportView.tsx에서 옮겼다.

export type Preset = 'thisWeek' | 'lastWeek' | 'thisMonth' | 'lastMonth' | 'custom'

export const PRESETS: [Preset, string][] = [
  ['thisWeek', '이번 주'],
  ['lastWeek', '지난 주'],
  ['thisMonth', '이번 달'],
  ['lastMonth', '지난 달'],
  ['custom', '직접 지정']
]

/** 고른 기간의 첫날과 마지막 날. 주는 월요일부터 일요일까지로 본다. (직접 지정은 이번 달) */
export function rangeOf(preset: Preset, now: Date = new Date()): [string, string] {
  const monday = addDays(ymd(now), -((now.getDay() + 6) % 7))
  if (preset === 'thisWeek') return [monday, addDays(monday, 6)]
  if (preset === 'lastWeek') return [addDays(monday, -7), addDays(monday, -1)]
  if (preset === 'lastMonth') {
    return [ymd(new Date(now.getFullYear(), now.getMonth() - 1, 1)), ymd(new Date(now.getFullYear(), now.getMonth(), 0))]
  }
  return [ymd(new Date(now.getFullYear(), now.getMonth(), 1)), ymd(new Date(now.getFullYear(), now.getMonth() + 1, 0))]
}

export function titleOf(preset: Preset): string {
  if (preset === 'thisMonth' || preset === 'lastMonth') return '월간 업무 보고'
  return preset === 'custom' ? '업무 보고' : '주간 업무 보고'
}

/** 내려받을 파일의 이름. 파일 이름에 쓸 수 없는 글자는 _로 바꾼다. */
export function fileNameOf(title: string, from: string, to: string): string {
  return `${`${title.replace(/\s/g, '')}_${from}_${to}`.replace(/[\\/:*?"<>|]/g, '_')}.md`
}
