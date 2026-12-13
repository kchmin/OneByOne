// 서식 있는 글(할 일의 메모, 메모지)을 다루는 함수들. 기존 앱의 RichText.tsx에서 옮겼다.
// 저장되는 모양은 기존 앱과 같은 HTML이다. 두 앱이 같은 DB를 쓰므로 서로 읽을 수 있어야 한다.

const ALLOWED_TAGS = new Set(['B', 'STRONG', 'I', 'EM', 'U', 'S', 'STRIKE', 'BR', 'DIV', 'P', 'UL', 'OL', 'LI', 'SPAN', 'FONT'])
const DROPPED_TAGS = ['SCRIPT', 'STYLE', 'IFRAME', 'OBJECT']
const HAS_TAG = /<\/?[a-z][^>]*>/i

/** 형광펜과 빨간 글자의 색. 글 안에 저장되는 값이라 기존 앱과 같아야 한다. */
export const MARK_COLOR = '#ffe95c'
export const RED_COLOR = '#e5484d'

export function escapeHtml(text: string): string {
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

/** 허용한 서식만 남기고 나머지 태그와 속성은 걷어 낸다. */
export function sanitize(html: string): string {
  const doc = new DOMParser().parseFromString(`<div>${html}</div>`, 'text/html')
  const clean = (node: Element): void => {
    for (const child of [...node.children]) {
      if (!ALLOWED_TAGS.has(child.tagName)) {
        if (DROPPED_TAGS.includes(child.tagName)) child.remove()
        else {
          clean(child)
          child.replaceWith(...child.childNodes)
        }
        continue
      }
      const element = child as HTMLElement
      const color = element.style?.color || (child.tagName === 'FONT' ? child.getAttribute('color') : '') || ''
      const background = element.style?.backgroundColor || ''
      for (const attr of [...child.attributes]) child.removeAttribute(attr.name)
      if (color) element.style.color = color
      if (background) element.style.backgroundColor = background
      clean(child)
    }
  }
  const root = doc.body.firstElementChild
  if (!root) return ''
  clean(root)
  return root.innerHTML
}

/** 저장된 값(서식 있는 글 또는 예전의 일반 글)을 화면에 넣을 HTML로 바꾼다. */
export function toHtml(value: string): string {
  if (HAS_TAG.test(value)) return sanitize(value)
  return escapeHtml(value).replace(/\r?\n/g, '<br>')
}

/** 서식을 뺀 글만 꺼낸다. 줄바꿈은 유지한다. */
export function toPlainText(value: string): string {
  if (!HAS_TAG.test(value)) return value
  const html = sanitize(value)
    .replace(/<br\s*\/?>\s*<\/(div|p|li)>/gi, '</$1>')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<(div|p|li)\b[^>]*>/gi, '\n')
  const doc = new DOMParser().parseFromString(`<div>${html}</div>`, 'text/html')
  return (doc.body.textContent ?? '').replace(/\n{3,}/g, '\n\n').trim()
}
