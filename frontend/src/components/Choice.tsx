import { cn } from '@/lib/utils'

type Props<T extends string> = {
  /** 무엇을 고르는지 (화면 낭독기용) */
  label: string
  /** [값, 이름, 설명] */
  options: readonly (readonly [T, string, string?])[]
  value: T
  disabled?: boolean
  onPick: (value: T) => void
}

/** 여러 개 가운데 하나를 고르는 알약 모양 단추 줄 */
export function Choice<T extends string>({ label, options, value, disabled, onPick }: Props<T>) {
  return (
    <div role="radiogroup" aria-label={label} className="flex flex-wrap gap-1">
      {options.map(([key, name, hint]) => (
        <button
          key={key}
          type="button"
          role="radio"
          aria-checked={value === key}
          title={hint}
          disabled={disabled}
          className={cn(
            'h-7 rounded-full border px-3 text-[13px] whitespace-nowrap outline-none focus-visible:ring-3 focus-visible:ring-ring/50 disabled:opacity-60',
            value === key
              ? 'border-primary bg-primary text-primary-foreground'
              : 'bg-background hover:bg-secondary disabled:hover:bg-background'
          )}
          onClick={() => onPick(key)}
        >
          {name}
        </button>
      ))}
    </div>
  )
}
