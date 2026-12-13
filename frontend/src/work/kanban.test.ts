import { describe, expect, it } from 'vitest'
import type { Task } from '@/shared/types'
import { cardsOf, dropIndex, positionAt } from './kanban'

const card = (id: number, position: number, status: Task['status'] = 'todo') => ({ id, position, status }) as Task

describe('kanban', () => {
  it('칸의 카드는 순서 값, 그다음 번호 순이다', () => {
    const tasks = [card(3, 2), card(1, 2), card(2, 1), card(4, 0, 'done')]
    expect(cardsOf(tasks, 'todo').map((t) => t.id)).toEqual([2, 1, 3])
    expect(cardsOf(tasks, 'doing')).toEqual([])
  })

  it('두 카드 사이에 놓으면 가운데 값이 된다', () => {
    expect(positionAt([card(1, 1), card(2, 2)], 1)).toBe(1.5)
  })

  it('맨 앞은 첫 카드보다 1 작고, 맨 뒤는 마지막 카드보다 1 크다', () => {
    const others = [card(1, 4), card(2, 6)]
    expect(positionAt(others, 0)).toBe(3)
    expect(positionAt(others, 2)).toBe(7)
    expect(positionAt(others, 99)).toBe(7)
  })

  it('빈 칸에 놓으면 1이다', () => {
    expect(positionAt([], 0)).toBe(1)
  })

  it('마우스가 카드의 위쪽 절반에 있으면 그 카드 앞, 아무 카드에도 안 걸리면 맨 뒤', () => {
    const boxes = [
      { top: 100, height: 40 },
      { top: 150, height: 40 }
    ]
    expect(dropIndex(boxes, 90)).toBe(0)
    expect(dropIndex(boxes, 119)).toBe(0)
    expect(dropIndex(boxes, 121)).toBe(1)
    expect(dropIndex(boxes, 171)).toBe(2)
    expect(dropIndex([], 10)).toBe(0)
  })
})
