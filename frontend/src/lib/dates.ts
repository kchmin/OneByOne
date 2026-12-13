// 날짜와 시각을 화면에 보여 주거나 입력 칸에 넣는 함수들. 기존 앱의 workStore.ts, util.ts에서 옮겼다.

const pad = (n: number): string => String(n).padStart(2, '0')

/** 현지 날짜를 YYYY-MM-DD로 */
export function ymd(date: Date): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function today(): string {
  return ymd(new Date())
}

const atMidnight = (day: string): Date => new Date(`${day}T00:00:00`)

/** "12.18 (금)" 같은 짧은 날짜 */
export function shortDate(day: string): string {
  const d = atMidnight(day)
  return `${d.getMonth() + 1}.${d.getDate()} (${'일월화수목금토'[d.getDay()]})`
}

/** 기간 표시: "12.5 (토) ~ 12.8 (화)", 한쪽만 있으면 "12.5 (토) ~" 또는 "~ 12.8 (화)" */
export function rangeLabel(from: string | null, to: string | null): string {
  if (from && to) return from === to ? shortDate(to) : `${shortDate(from)} ~ ${shortDate(to)}`
  if (from) return `${shortDate(from)} ~`
  if (to) return `~ ${shortDate(to)}`
  return ''
}

/** from부터 to까지의 날짜 목록 (너무 긴 기간은 92일까지만) */
export function daysBetween(from: string, to: string): string[] {
  const days: string[] = []
  const end = atMidnight(to)
  for (const d = atMidnight(from); d <= end && days.length < 92; d.setDate(d.getDate() + 1)) days.push(ymd(d))
  return days.length ? days : [from]
}

/** 날짜를 n일 옮긴다. */
export function addDays(day: string, n: number): string {
  const d = atMidnight(day)
  d.setDate(d.getDate() + n)
  return ymd(d)
}

export function dayDiff(from: string, to: string): number {
  return Math.round((atMidnight(to).getTime() - atMidnight(from).getTime()) / 86_400_000)
}

/** ISO 시각을 datetime-local 입력 값으로 바꾼다. */
export function toLocalInput(iso: string): string {
  const d = new Date(iso)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** "2026.12.18 (금) 09:30" */
export function formatDate(iso: string): string {
  const d = new Date(iso)
  const day = '일월화수목금토'[d.getDay()]
  return `${d.getFullYear()}.${pad(d.getMonth() + 1)}.${pad(d.getDate())} (${day}) ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** "09:30" */
export function formatTime(iso: string): string {
  const d = new Date(iso)
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`
}
