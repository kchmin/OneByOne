import { describe, expect, it } from 'vitest'
import type { Memo } from '@/shared/types'
import { canvasSize, clampSize, memoColumns, stackOrder, topZ } from './memoBoard'

const memo = (patch: Partial<Memo>) => ({ id: 1, x: 20, y: 20, w: 250, h: 250, z: 1, pinned: false, ...patch }) as Memo

describe('메모판', () => {
  it('한 줄에 들어가는 메모지 수', () => {
    expect(memoColumns(1200)).toBe(4)
    expect(memoColumns(296)).toBe(1)
    expect(memoColumns(100)).toBe(1)
  })

  it('크기는 160~900 사이로 맞춘다', () => {
    expect([clampSize(10), clampSize(300.4), clampSize(5000)]).toEqual([160, 300, 900])
  })

  it('판은 가장 멀리 놓인 메모지까지 넓어진다', () => {
    expect(canvasSize([])).toEqual({ width: 0, height: 0 })
    expect(canvasSize([memo({}), memo({ x: 900, y: 40, w: 300, h: 600 })])).toEqual({ width: 1240, height: 700 })
  })

  it('맨 위 순서와 겹치는 순서', () => {
    expect(topZ([memo({ z: 3 }), memo({ z: 7 })])).toBe(7)
    expect(topZ([])).toBe(0)
    expect(stackOrder(memo({ z: 5 }), false)).toBe(5)
    expect(stackOrder(memo({ z: 5, pinned: true }), false)).toBe(100005)
    expect(stackOrder(memo({ z: 5 }), true)).toBe(1000005)
  })
})
