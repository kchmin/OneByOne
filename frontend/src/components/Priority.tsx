import { PRIORITIES, priorityOf } from '@/lib/priority'
import { cn } from '@/lib/utils'

/** 제목 앞에 붙는 색 점. 색을 고르지 않았으면 표시하지 않는다. */
export function PriorityDot({ priority }: { priority: number }) {
  const p = priorityOf(priority)
  if (!p) return null
  return (
    <span
      role="img"
      aria-label={`중요도: ${p.name} (${p.label})`}
      title={`중요도: ${p.name} (${p.label})`}
      className={cn('inline-block size-2.5 shrink-0 rounded-full', p.dot)}
    />
  )
}

type PickerProps = {
  value: number
  onChange: (priority: number) => void
  /** 이름 없이 색 점만 보여 준다 (입력 칸 옆처럼 좁은 곳). */
  isCompact?: boolean
}

/** 중요도 색을 고른다. 고른 색을 한 번 더 누르면 색 없음으로 돌아간다. */
export function PriorityPicker({ value, onChange, isCompact = false }: PickerProps) {
  const current = priorityOf(value)?.value ?? 0
  return (
    <div className="flex flex-wrap gap-1" role="group" aria-label="중요도 색">
      {PRIORITIES.map((p) => {
        const isActive = current === p.value
        const title = `${p.name} (${p.label})${isActive ? ' — 다시 누르면 색 없음' : ''}`
        return (
          <button
            key={p.value}
            type="button"
            aria-pressed={isActive}
            aria-label={isCompact ? title : undefined}
            title={title}
            className={cn(
              'flex h-8 items-center gap-2 rounded-md border px-2 text-[13px] text-muted-foreground hover:bg-accent',
              isActive ? 'border-ring bg-accent text-foreground' : 'border-transparent'
            )}
            onClick={() => onChange(isActive ? 0 : p.value)}
          >
            <span className={cn('inline-block size-3 rounded-full', p.dot)} />
            {!isCompact && `${p.name} · ${p.label}`}
          </button>
        )
      })}
    </div>
  )
}
