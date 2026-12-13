import type { Memo, MemoColor } from '@/shared/types'

// 메모판의 크기 계산. 기존 앱의 MemoView.tsx와 workStore.ts에서 옮겼다.

export const MEMO_COLORS: MemoColor[] = ['yellow', 'pink', 'blue', 'green', 'purple']

export const MEMO_COLOR_NAME: Record<MemoColor, string> = {
  yellow: '노랑',
  pink: '분홍',
  blue: '파랑',
  green: '초록',
  purple: '보라'
}

/** 메모지 크기를 조절할 수 있는 범위 (서버의 MemoLayout과 같다) */
export const NOTE_MIN = 160
export const NOTE_MAX = 900

export const clampSize = (n: number): number => Math.min(NOTE_MAX, Math.max(NOTE_MIN, Math.round(n)))

/** 메모판 한 줄에 들어가는 메모지 수. 새 메모지의 빈자리를 찾는 데 쓴다. */
export function memoColumns(boardWidth: number): number {
  return Math.max(1, Math.floor((boardWidth - 20) / 276))
}

/** 맨 위에 있는 메모지의 순서 */
export const topZ = (memos: Memo[]): number => memos.reduce((max, memo) => Math.max(max, memo.z), 0)

/** 메모지가 놓인 곳까지 판이 넓어지도록 잡은 크기 */
export function canvasSize(memos: Memo[]): { width: number; height: number } {
  return {
    width: memos.reduce((max, memo) => Math.max(max, memo.x + memo.w + 40), 0),
    height: memos.reduce((max, memo) => Math.max(max, memo.y + memo.h + 60), 0)
  }
}

/** 겹치는 순서: 고정한 것은 늘 위에, 끌고 있는 것은 그보다도 위에 */
export const stackOrder = (memo: Memo, isMoving: boolean): number =>
  memo.z + (memo.pinned ? 100000 : 0) + (isMoving ? 1000000 : 0)
