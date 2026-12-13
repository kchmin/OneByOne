import { useState } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { shortDate, today } from '@/lib/dates'
import { cn } from '@/lib/utils'
import type { Sprint } from '@/shared/types'
import { DAILY_FIELDS, draftOf, firstLine, withLog, type DailyDraft } from './daily'
import { useScrumLogs } from './useScrumLogs'
import { useWork } from './WorkContext'

const EMPTY: DailyDraft = { yesterday: '', today: '', blockers: '' }

/** 날마다 "어제 한 일 / 오늘 할 일 / 막히는 점"을 적어 두는 기록. 동작은 기존 앱과 같다. */
export function DailyScrum({ sprint, initialDate }: { sprint: Sprint | null; initialDate?: string }) {
  const work = useWork()
  const [logs, setLogs] = useScrumLogs()
  const [date, setDate] = useState(initialDate ?? today())
  const [draft, setDraft] = useState<DailyDraft>(EMPTY)
  const [isDirty, setIsDirty] = useState(false)
  const [isDeleting, setIsDeleting] = useState(false)

  const saved = logs.find((log) => log.date === date)

  // 날짜를 바꾸거나 그 날짜의 기록이 생기고 없어지면 입력란을 맞춘다. 고치던 내용은 버린다(기존 앱과 같다).
  const [shown, setShown] = useState<{ date: string; id: number | undefined }>({ date, id: undefined })
  if (shown.date !== date || shown.id !== saved?.id) {
    setShown({ date, id: saved?.id })
    setDraft(saved ? { yesterday: saved.yesterday, today: saved.today, blockers: saved.blockers } : EMPTY)
    setIsDirty(false)
  }

  const handleSave = async () => {
    try {
      const log = await api.saveScrumLog({ date, ...draft })
      setLogs((list) => withLog(list, log))
      setIsDirty(false)
      toast.success('데일리 스크럼을 저장했습니다.')
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  const handleDelete = async () => {
    setIsDeleting(false)
    if (!saved) return
    try {
      await api.deleteScrumLog(saved.id)
      setLogs((list) => list.filter((log) => log.id !== saved.id))
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  /** 할 일 데이터에서 초안을 만든다. 비어 있는 칸만 채운다. */
  const handleAutofill = () => {
    const auto = draftOf(work.tasks, logs, sprint, date)
    setDraft((current) => ({
      yesterday: current.yesterday.trim() ? current.yesterday : auto.yesterday,
      today: current.today.trim() ? current.today : auto.today,
      blockers: current.blockers.trim() ? current.blockers : auto.blockers
    }))
    setIsDirty(true)
    if (!auto.yesterday && !auto.today && !auto.blockers) {
      toast('채울 내용이 없습니다. 완료했거나 진행 중인 할 일이 없습니다.')
    }
  }

  return (
    <div className="grid min-h-0 flex-1 gap-4 lg:grid-cols-[minmax(0,1fr)_320px]">
      <section aria-label="데일리 스크럼 기록" className="flex min-h-0 flex-col gap-4 overflow-y-auto rounded-lg border bg-card p-4">
        <div className="flex flex-wrap items-center gap-2">
          <Input
            type="date"
            aria-label="기록할 날짜"
            className="w-40"
            value={date}
            onChange={(event) => event.target.value && setDate(event.target.value)}
          />
          <Button variant="secondary" size="sm" onClick={() => setDate(today())}>
            오늘
          </Button>
          <span className="text-muted-foreground" data-daily-state>
            {saved ? (isDirty ? '저장하지 않은 변경이 있습니다' : '저장됨') : '아직 기록이 없습니다'}
          </span>
          <div className="ml-auto flex flex-wrap items-center gap-2">
            <Button variant="secondary" title="완료한 일, 진행 중인 일, 기한 지난 일로 빈칸을 채웁니다" onClick={handleAutofill}>
              할 일에서 자동 채우기
            </Button>
            {saved && (
              <Button variant="ghost" className="text-destructive hover:text-destructive" onClick={() => setIsDeleting(true)}>
                삭제
              </Button>
            )}
            <Button disabled={!isDirty} onClick={() => void handleSave()}>
              저장
            </Button>
          </div>
        </div>
        {DAILY_FIELDS.map(([key, label, hint]) => (
          <div key={key} className="flex flex-col gap-1.5">
            <Label htmlFor={`daily-${key}`} className="text-muted-foreground">{label}</Label>
            <Textarea
              id={`daily-${key}`}
              rows={5}
              placeholder={hint}
              value={draft[key]}
              onChange={(event) => {
                setDraft((current) => ({ ...current, [key]: event.target.value }))
                setIsDirty(true)
              }}
            />
          </div>
        ))}
      </section>

      <section aria-label="지난 기록" className="flex min-h-0 flex-col gap-1 overflow-y-auto rounded-lg border bg-card p-3">
        <h3 className="px-1 pb-1 text-[13px] text-muted-foreground">지난 기록</h3>
        {logs.length === 0 && <p className="px-1 py-3 text-center text-muted-foreground">저장한 기록이 없습니다.</p>}
        {logs.map((log) => (
          <button
            key={log.id}
            type="button"
            aria-current={log.date === date ? 'true' : undefined}
            className={cn(
              'flex flex-col items-start gap-0.5 rounded-md px-2 py-1.5 text-left hover:bg-accent',
              log.date === date && 'bg-accent'
            )}
            onClick={() => setDate(log.date)}
          >
            <b className="font-semibold">{shortDate(log.date)}</b>
            <span className="w-full truncate text-xs text-muted-foreground">{firstLine(log)}</span>
          </button>
        ))}
      </section>

      <ConfirmDialog
        open={isDeleting}
        title={`${shortDate(date)} 기록을 삭제할까요?`}
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => void handleDelete()}
        onCancel={() => setIsDeleting(false)}
      />
    </div>
  )
}
