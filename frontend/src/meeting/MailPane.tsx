import { useRef, useState, type ReactNode } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import type { Meeting, MeetingJobState } from '@/shared/types'

type Props = {
  meeting: Meeting
  /** 메일 초안 쓰기의 상태 (쓴 적이 없으면 없다) */
  job: MeetingJobState | undefined
  /** 회의록을 정리하는 중인지. 그동안은 초안을 쓰지 않는다. */
  isGenerating: boolean
  /** 머리줄 왼쪽에 놓을 것 (회의록 / 결과 메일 탭) */
  tabs: ReactNode
  /** 고친 초안을 저장했을 때 */
  onSaved: (meeting: Meeting) => void
}

/** 참석자에게 보낼 회의 결과 메일의 초안. 바로 고칠 수 있고, 다른 곳을 누르면 저장한다. */
export function MailPane({ meeting, job, isGenerating, tabs, onSaved }: Props) {
  /** 고치는 중인 글. 고치지 않았으면 null */
  const [draft, setDraft] = useState<string | null>(null)
  /** 저장이 끝난 뒤에 다시 쓰기를 시작하려고 기억해 둔다. */
  const saving = useRef<Promise<unknown>>(Promise.resolve())
  const isMailing = job?.running ?? false
  const hasMinutes = meeting.minutes.trim() !== ''

  // 새로 쓰기 시작하면 고치던 글은 버린다. (새 초안이 그 자리에 온다)
  const [wasMailing, setWasMailing] = useState(isMailing)
  if (wasMailing !== isMailing) {
    setWasMailing(isMailing)
    if (isMailing) setDraft(null)
  }

  const text = isMailing ? (job?.text ?? '') : (draft ?? meeting.followupMail)

  const save = () => {
    if (draft === null || draft === meeting.followupMail) return
    saving.current = api.saveFollowupMail(meeting.id, draft).then(
      (saved) => {
        onSaved(saved)
        setDraft((current) => (current === saved.followupMail ? null : current))
      },
      (cause: unknown) => toast.error(errorMessage(cause))
    )
  }

  return (
    <section aria-label="결과 메일" className="flex min-h-0 flex-col rounded-lg border bg-card">
      <div className="flex min-h-11 flex-wrap items-center gap-2 border-b px-4 py-1.5">
        {tabs}
        {isMailing && (
          <span role="status" className="rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground">
            쓰는 중…
          </span>
        )}
        <div className="flex-1" />
        <Button
          variant="secondary"
          size="sm"
          disabled={isMailing || isGenerating || !hasMinutes}
          title="지금 회의록으로 참석자에게 보낼 결과 메일 초안을 씁니다"
          onClick={() =>
            void saving.current
              .then(() => api.writeFollowupMail(meeting.id))
              .catch((cause: unknown) => toast.error(errorMessage(cause)))
          }
        >
          {meeting.followupMail.trim() ? '다시 쓰기' : '메일 초안 쓰기'}
        </Button>
        <Button
          size="sm"
          disabled={isMailing || !text.trim()}
          onClick={() => {
            void navigator.clipboard.writeText(text)
            toast.success('메일 초안을 복사했습니다.')
          }}
        >
          복사
        </Button>
      </div>
      {job?.error && !isMailing && (
        <p role="alert" className="border-b px-4 py-2 text-destructive">
          {job.error}
        </p>
      )}
      <Textarea
        aria-label="결과 메일 초안"
        className="min-h-0 flex-1 resize-none rounded-none border-0 p-4 text-[15px] leading-[1.7] shadow-none focus-visible:ring-0 dark:bg-transparent"
        placeholder={
          hasMinutes
            ? '"메일 초안 쓰기"를 누르면 회의록을 바탕으로 참석자에게 보낼 메일을 씁니다.'
            : '회의록이 만들어진 뒤에 쓸 수 있습니다.'
        }
        value={text}
        readOnly={isMailing}
        onChange={(event) => setDraft(event.target.value)}
        onBlur={save}
      />
    </section>
  )
}
