import { X } from 'lucide-react'
import { useId, useState } from 'react'
import { parseNames } from '@/meeting/format'

type Props = {
  value: string[]
  /** 예전에 참석자로 쓴 이름. 입력란의 추천 목록에 나온다. */
  suggestions: string[]
  onChange: (value: string[]) => void
  /** 화면 낭독기에 알려 줄 이름 */
  label: string
}

/** 참석자 이름을 하나씩 추가하는 입력란. Enter나 쉼표로 추가하고, 빈 칸에서 Backspace로 마지막 이름을 지운다. */
export function AttendeeInput({ value, suggestions, onChange, label }: Props) {
  const [text, setText] = useState('')
  const listId = useId()

  const handleAdd = (raw: string) => {
    const names = parseNames(raw, value)
    setText('')
    if (names.length) onChange([...value, ...names])
  }

  return (
    <div className="flex min-h-9 flex-wrap items-center gap-1.5 rounded-md border border-input px-2 py-1 focus-within:border-ring">
      {value.map((name) => (
        <span key={name} data-attendee className="flex items-center gap-1 rounded-sm bg-secondary py-0.5 pr-1 pl-2 text-[13px]">
          {name}
          <button
            type="button"
            title="삭제"
            aria-label={`${name} 삭제`}
            className="rounded-xs text-muted-foreground hover:text-foreground"
            onClick={() => onChange(value.filter((item) => item !== name))}
          >
            <X className="size-3.5" />
          </button>
        </span>
      ))}
      <input
        list={listId}
        aria-label={label}
        className="min-w-28 flex-1 bg-transparent py-0.5 outline-none placeholder:text-subtle-foreground"
        value={text}
        placeholder={value.length ? '이름 추가' : '이름을 입력하고 Enter'}
        onChange={(event) => {
          const next = event.target.value
          // 추천 목록에서 고르면 바로 추가한다.
          if (suggestions.includes(next) && !value.includes(next) && next.length > text.length + 1) handleAdd(next)
          else if (/[,，]/.test(next)) handleAdd(next)
          else setText(next)
        }}
        onKeyDown={(event) => {
          if (event.nativeEvent.isComposing) return
          if (event.key === 'Enter') {
            event.preventDefault()
            handleAdd(text)
          } else if (event.key === 'Backspace' && !text && value.length) {
            onChange(value.slice(0, -1))
          }
        }}
        onBlur={() => handleAdd(text)}
      />
      <datalist id={listId}>
        {suggestions
          .filter((name) => !value.includes(name))
          .map((name) => (
            <option key={name} value={name} />
          ))}
      </datalist>
    </div>
  )
}
