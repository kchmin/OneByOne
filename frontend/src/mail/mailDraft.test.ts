import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EMPTY_DRAFT, loadMailDraft, saveMailDraft } from './mailDraft'

describe('메일 다듬기에서 쓰던 내용', () => {
  // 테스트는 브라우저 밖에서 도므로 저장소를 대신 끼운다.
  beforeEach(() => {
    const items = new Map<string, string>()
    vi.stubGlobal('localStorage', {
      getItem: (key: string) => items.get(key) ?? null,
      setItem: (key: string, value: string) => void items.set(key, value)
    })
  })

  it('보관한 것이 없으면 기본값이다', () => {
    expect(loadMailDraft()).toEqual(EMPTY_DRAFT)
  })

  it('보관한 것을 다시 읽는다', () => {
    const draft = { ...EMPTY_DRAFT, text: '원문', result: '바꾼 글', tone: 'firm' as const, language: 'en' as const, note: '짧게' }
    saveMailDraft(draft)
    expect(loadMailDraft()).toEqual(draft)
  })

  it('일부만 있으면 나머지는 기본값으로 채운다', () => {
    localStorage.setItem('onebyone-mail', JSON.stringify({ text: '원문' }))
    expect(loadMailDraft()).toEqual({ ...EMPTY_DRAFT, text: '원문' })
  })

  it('깨진 값이나 글자가 아닌 값은 버린다', () => {
    localStorage.setItem('onebyone-mail', '{깨짐')
    expect(loadMailDraft()).toEqual(EMPTY_DRAFT)
    localStorage.setItem('onebyone-mail', JSON.stringify({ text: 3, result: null, extra: '모르는 항목', note: '메모' }))
    expect(loadMailDraft()).toEqual({ ...EMPTY_DRAFT, note: '메모' })
    localStorage.setItem('onebyone-mail', 'null')
    expect(loadMailDraft()).toEqual(EMPTY_DRAFT)
  })
})
