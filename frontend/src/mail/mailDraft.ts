import type { MailRequest } from '@/shared/types'

/** 메일 다듬기 화면에서 쓰던 내용. 화면을 옮겼다 돌아와도 남도록 이 브라우저에 보관한다. */
export type MailDraft = {
  text: string
  result: string
  tone: MailRequest['tone']
  audience: MailRequest['audience']
  length: MailRequest['length']
  language: MailRequest['language']
  note: string
}

const KEY = 'onebyone-mail'

export const EMPTY_DRAFT: MailDraft = {
  text: '',
  result: '',
  tone: 'polite',
  audience: 'none',
  length: 'same',
  language: 'ko',
  note: ''
}

export function loadMailDraft(): MailDraft {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(KEY) ?? '{}')
    if (typeof saved !== 'object' || saved === null) return EMPTY_DRAFT
    // 글자가 아닌 값이 들어 있으면 버린다.
    const texts = Object.fromEntries(Object.entries(saved).filter(([key, value]) => key in EMPTY_DRAFT && typeof value === 'string'))
    return { ...EMPTY_DRAFT, ...texts }
  } catch {
    return EMPTY_DRAFT
  }
}

export function saveMailDraft(draft: MailDraft): void {
  localStorage.setItem(KEY, JSON.stringify(draft))
}
