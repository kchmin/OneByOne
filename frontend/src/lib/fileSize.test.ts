import { expect, it } from 'vitest'
import { sizeLabel } from './fileSize'

it('크기에 맞는 단위로 적는다', () => {
  expect(sizeLabel(0)).toBe('0B')
  expect(sizeLabel(1023)).toBe('1023B')
  expect(sizeLabel(1024)).toBe('1KB')
  expect(sizeLabel(1536)).toBe('2KB')
  expect(sizeLabel(1024 * 1024)).toBe('1.0MB')
  expect(sizeLabel(3.44 * 1024 * 1024)).toBe('3.4MB')
})
