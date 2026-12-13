import { Palette } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { api, errorMessage } from '@/api'
import { Command, CommandDialog, CommandGroup, CommandInput, CommandItem, CommandList } from '@/components/ui/command'
import { cn } from '@/lib/utils'
import type { SearchResult } from '@/shared/types'
import { MENU } from './menu'
import { highlightParts, KIND_LABEL, KIND_ORDER, SEARCH_DELAY_MS, whenLabel } from './search'

type Props = {
  open: boolean
  onOpenChange: (open: boolean) => void
  /** 결과를 골랐을 때 */
  onOpen: (result: SearchResult) => void
}

const SCREENS = [...MENU.map((item) => ({ path: item.path, label: item.label, icon: item.icon })), { path: '/design', label: '디자인 확인', icon: Palette }]

/**
 * Ctrl+K로 여는 검색 창. 회의, 할 일, 일정, 메모, 데일리 스크럼을 한 번에 찾는다.
 * 화면 이름으로 옮겨 가는 것도 함께 된다 (기존 앱에는 없던 것).
 */
export function SearchPalette({ open, onOpenChange, onOpen }: Props) {
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<SearchResult[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  /** 가장 최근 검색의 번호. 늦게 도착한 이전 검색 결과를 버리는 데 쓴다. */
  const latest = useRef(0)

  useEffect(() => () => clearTimeout(timer.current), [])

  const handleQueryChange = (value: string) => {
    setQuery(value)
    clearTimeout(timer.current)
    const ticket = ++latest.current
    const text = value.trim()
    if (!text) {
      setResults(null)
      setError(null)
      return
    }
    timer.current = setTimeout(() => {
      api
        .search(text)
        .then((found) => {
          if (ticket !== latest.current) return
          setResults(found)
          setError(null)
        })
        .catch((cause: unknown) => {
          if (ticket === latest.current) setError(errorMessage(cause))
        })
    }, SEARCH_DELAY_MS)
  }

  const handleOpenChange = (next: boolean) => {
    // 닫으면 다음에 빈 창으로 열리게 한다.
    if (!next) handleQueryChange('')
    onOpenChange(next)
  }

  const handleGo = (path: string) => {
    handleOpenChange(false)
    void navigate(path)
  }

  const handleChoose = (result: SearchResult) => {
    handleOpenChange(false)
    onOpen(result)
  }

  const text = query.trim()
  const screens = SCREENS.filter((screen) => screen.label.toLowerCase().includes(text.toLowerCase()))
  const isEmpty = results !== null && results.length === 0 && screens.length === 0

  return (
    <CommandDialog
      open={open}
      onOpenChange={handleOpenChange}
      title="검색"
      description="회의, 할 일, 일정, 메모, 데일리 스크럼에서 찾거나 화면 이름으로 이동합니다."
      className="sm:max-w-2xl"
    >
      {/* 걸러 내는 것은 서버가 하므로 목록을 그대로 보여 준다. */}
      <Command shouldFilter={false}>
        <CommandInput placeholder="회의, 할 일, 일정, 메모에서 찾기" value={query} onValueChange={handleQueryChange} />
        <CommandList className="max-h-[60vh]">
          {error && <p role="alert" className="px-4 py-3 text-destructive">{error}</p>}
          {!text && !error && (
            <p className="px-4 pt-3 pb-1 text-xs text-muted-foreground">
              찾을 말을 입력하세요. 위아래 화살표로 고르고 Enter로 엽니다.
            </p>
          )}
          {isEmpty && <p className="px-4 py-6 text-center text-muted-foreground">"{text}"에 해당하는 내용이 없습니다.</p>}
          {KIND_ORDER.map((kind) => {
            const group = (results ?? []).filter((result) => result.kind === kind)
            if (group.length === 0) return null
            return (
              <CommandGroup key={kind} heading={`${KIND_LABEL[kind]} ${group.length}`}>
                {group.map((result) => (
                  <CommandItem
                    key={`${result.kind}-${result.id}`}
                    value={`${result.kind}-${result.id}`}
                    data-kind={result.kind}
                    className="items-baseline gap-3"
                    onSelect={() => handleChoose(result)}
                  >
                    <span className={cn('max-w-[45%] shrink-0 truncate font-medium', result.done && 'text-muted-foreground line-through')}>
                      <Highlight text={result.title} query={text} />
                    </span>
                    <span className="min-w-0 flex-1 truncate text-xs text-muted-foreground">
                      <Highlight text={result.snippet} query={text} />
                    </span>
                    <span className="shrink-0 text-xs text-muted-foreground tabular-nums">{whenLabel(result)}</span>
                  </CommandItem>
                ))}
              </CommandGroup>
            )
          })}
          {screens.length > 0 && (
            <CommandGroup heading="화면">
              {screens.map((screen) => (
                <CommandItem key={screen.path} value={`screen-${screen.path}`} onSelect={() => handleGo(screen.path)}>
                  <screen.icon />
                  {screen.label}
                </CommandItem>
              ))}
            </CommandGroup>
          )}
        </CommandList>
      </Command>
    </CommandDialog>
  )
}

/** 찾은 말을 굵게 표시한다. */
function Highlight({ text, query }: { text: string; query: string }) {
  const parts = highlightParts(text, query)
  if (!parts) return <>{text}</>
  return (
    <>
      {parts[0]}
      <mark className="rounded-xs bg-primary/25 font-semibold text-foreground">{parts[1]}</mark>
      {parts[2]}
    </>
  )
}
