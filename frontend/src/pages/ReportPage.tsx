import { useEffect, useRef, useState } from 'react'
import Markdown from 'react-markdown'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import { useLlmStatus } from '@/app/useLlmStatus'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import { cn } from '@/lib/utils'
import { fileNameOf, PRESETS, rangeOf, titleOf, type Preset } from '@/report/range'

const BADGE = 'rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground'

/** 기간을 골라 완료한 일, 회의, 일정, 스프린트를 모은 업무 보고서를 만든다. */
export function ReportPage() {
  const [preset, setPreset] = useState<Preset>('thisWeek')
  const [[from, to], setRange] = useState<[string, string]>(() => rangeOf('thisWeek'))
  const [text, setText] = useState('')
  /** AI로 다듬기 전의 초안. 되돌릴 때 쓴다. */
  const [draft, setDraft] = useState('')
  const [isEditing, setIsEditing] = useState(false)
  const [isPolishing, setIsPolishing] = useState(false)
  /** 초안을 읽어 온 기간과 제목. 지금 고른 것과 다르면 아직 읽는 중이다. */
  const [loadedKey, setLoadedKey] = useState('')
  /** "새로 만들기"를 누른 횟수. 바뀌면 초안을 다시 읽는다. */
  const [reloads, setReloads] = useState(0)
  /** 다듬는 중인 글을 받아도 되는지 */
  const polishing = useRef(false)
  const llm = useLlmStatus()

  const title = titleOf(preset)

  const key = `${from}|${to}|${title}|${reloads}`
  const isLoading = loadedKey !== key

  // 기간을 바꾸거나 "새로 만들기"를 누르면 초안을 다시 만든다. 늦게 온 예전 답은 버린다.
  useEffect(() => {
    let ignore = false
    api
      .buildReport(from, to, title)
      .then(
        (report) => {
          if (ignore) return
          setText(report)
          setDraft(report)
          setIsEditing(false)
        },
        (cause: unknown) => {
          if (!ignore) toast.error(errorMessage(cause))
        }
      )
      .finally(() => {
        if (!ignore) setLoadedKey(`${from}|${to}|${title}|${reloads}`)
      })
    return () => {
      ignore = true
    }
  }, [from, to, title, reloads])

  useEffect(
    () =>
      subscribe<{ text: string }>('reportProgress', (progress) => {
        if (polishing.current) setText(progress.text)
      }),
    []
  )

  const handlePolish = async () => {
    polishing.current = true
    setIsPolishing(true)
    setIsEditing(false)
    try {
      const polished = await api.polishReport(draft)
      polishing.current = false
      setText(polished)
    } catch (cause) {
      polishing.current = false
      setText(draft)
      toast.error(errorMessage(cause))
    } finally {
      setIsPolishing(false)
    }
  }

  const handleChoose = (next: Preset) => {
    setPreset(next)
    if (next !== 'custom') setRange(rangeOf(next))
  }

  /** 보고서를 마크다운 파일로 내려받는다. (기존 앱의 "파일로 저장") */
  const handleSave = () => {
    const name = fileNameOf(title, from, to)
    const url = URL.createObjectURL(new Blob([text], { type: 'text/markdown;charset=utf-8' }))
    const link = document.createElement('a')
    link.href = url
    link.download = name
    link.click()
    URL.revokeObjectURL(url)
    toast.success(`내려받았습니다: ${name}`)
  }

  const isPolished = text !== draft && !isPolishing

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center gap-3">
        <h1>업무 보고서</h1>
        <div role="tablist" aria-label="기간" className="flex gap-1 rounded-md bg-secondary p-1">
          {PRESETS.map(([key, label]) => (
            <button
              key={key}
              role="tab"
              aria-selected={preset === key}
              disabled={isPolishing}
              className={cn(
                'h-7 rounded-sm px-3 text-[13px] text-muted-foreground disabled:opacity-60',
                preset === key && 'bg-background text-foreground shadow-sm'
              )}
              onClick={() => handleChoose(key)}
            >
              {label}
            </button>
          ))}
        </div>
        <Input
          type="date"
          className="w-40"
          aria-label="기간 시작일"
          value={from}
          max={to || undefined}
          disabled={isPolishing}
          onChange={(event) => {
            setPreset('custom')
            if (event.target.value) setRange([event.target.value, to])
          }}
        />
        <span className="text-xs text-muted-foreground">~</span>
        <Input
          type="date"
          className="w-40"
          aria-label="기간 종료일"
          value={to}
          min={from || undefined}
          disabled={isPolishing}
          onChange={(event) => {
            setPreset('custom')
            if (event.target.value) setRange([from, event.target.value])
          }}
        />
      </header>

      <section aria-label="보고서" className="flex min-h-0 flex-1 flex-col rounded-lg border bg-card">
        <div className="flex min-h-11 flex-wrap items-center gap-2 border-b px-4 py-1.5">
          <h3>{title}</h3>
          {isPolishing && (
            <span role="status" className={BADGE}>
              AI가 다듬는 중…
            </span>
          )}
          {isPolished && <span className={BADGE}>다듬은 글</span>}
          <div className="flex-1" />
          {isPolished && (
            <Button variant="secondary" size="sm" title="AI로 다듬기 전의 초안으로 되돌립니다" onClick={() => setText(draft)}>
              초안으로 되돌리기
            </Button>
          )}
          <Button
            variant="secondary"
            size="sm"
            disabled={isPolishing || isLoading}
            title="지금 데이터로 초안을 다시 만듭니다"
            onClick={() => setReloads((count) => count + 1)}
          >
            새로 만들기
          </Button>
          <Button
            variant="secondary"
            size="sm"
            disabled={isPolishing || isLoading || !llm?.ok || !draft.trim()}
            title={
              !llm || llm.ok
                ? '설정에서 고른 모델이 초안을 보고서 문체로 다시 씁니다'
                : (llm.error ?? '글쓰기 모델에 연결되지 않았습니다')
            }
            onClick={() => void handlePolish()}
          >
            AI로 다듬기
          </Button>
          <Button variant="secondary" size="sm" disabled={isPolishing} onClick={() => setIsEditing((editing) => !editing)}>
            {isEditing ? '미리보기' : '편집'}
          </Button>
          <Button
            variant="secondary"
            size="sm"
            disabled={!text.trim()}
            onClick={() => {
              void navigator.clipboard.writeText(text)
              toast.success('보고서를 복사했습니다.')
            }}
          >
            복사
          </Button>
          <Button size="sm" disabled={isPolishing || !text.trim()} onClick={handleSave}>
            파일로 저장
          </Button>
        </div>
        {isEditing ? (
          <Textarea
            aria-label="보고서 편집"
            className="min-h-0 flex-1 resize-none rounded-none border-0 p-4 font-mono shadow-none focus-visible:ring-0 dark:bg-transparent"
            value={text}
            onChange={(event) => setText(event.target.value)}
          />
        ) : (
          <div className="minutes report-body min-h-0 flex-1 overflow-y-auto" data-report>
            {isLoading ? (
              <p className="py-6 text-center text-muted-foreground">보고서를 만드는 중…</p>
            ) : (
              <Markdown>{text}</Markdown>
            )}
          </div>
        )}
      </section>
    </div>
  )
}
