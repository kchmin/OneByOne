import { useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import { LlmStatusNote } from '@/app/LlmStatusNote'
import { useLlmStatus } from '@/app/useLlmStatus'
import { Choice } from '@/components/Choice'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import { loadMailDraft, saveMailDraft, type MailDraft } from '@/mail/mailDraft'
import type { MailRequest } from '@/shared/types'

const TONES: [MailRequest['tone'], string, string][] = [
  ['polite', '정중하게', '격식을 갖춘 공손한 말투'],
  ['soft', '부드럽게', '부담 주지 않는 완곡한 말투'],
  ['concise', '간결하게', '용건 먼저, 군더더기 없이'],
  ['friendly', '친근하게', '편안하지만 예의 있는 말투'],
  ['firm', '단호하게', '요구와 기한을 분명하게'],
  ['apology', '사과', '문제를 인정하고 사과'],
  ['thanks', '감사', '고마운 점을 구체적으로'],
  ['decline', '거절', '정중하지만 분명한 거절']
]

const AUDIENCES: [MailRequest['audience'], string][] = [
  ['none', '지정 안 함'],
  ['boss', '상사'],
  ['peer', '동료'],
  ['customer', '고객'],
  ['partner', '거래처']
]

const LENGTHS: [MailRequest['length'], string][] = [
  ['shorter', '짧게'],
  ['same', '비슷하게'],
  ['longer', '넉넉하게']
]

const LANGUAGES: [MailRequest['language'], string][] = [
  ['ko', '한국어'],
  ['en', '영어로']
]

const PANE = 'flex min-h-0 flex-col rounded-lg border bg-card'
const PANE_HEAD = 'flex min-h-11 flex-wrap items-center gap-2 border-b px-4 py-1.5'
const PANE_TEXT =
  'min-h-0 flex-1 resize-none rounded-none border-0 p-4 text-[15px] leading-[1.7] shadow-none focus-visible:ring-0 dark:bg-transparent'

/** 메일 초안을 넣고 말투를 고르면 그 말투에 맞게 다시 써 주는 화면 */
export function MailPage() {
  const [draft, setDraft] = useState<MailDraft>(loadMailDraft)
  const [isRunning, setIsRunning] = useState(false)
  /** 쓰는 중인 글을 받아도 되는지. 멈춘 뒤 늦게 온 글은 버린다. */
  const running = useRef(false)
  const llm = useLlmStatus()
  const set = (patch: Partial<MailDraft>) => setDraft((current) => ({ ...current, ...patch }))

  useEffect(() => saveMailDraft(draft), [draft])

  useEffect(
    () =>
      subscribe<{ text: string }>('mailProgress', ({ text }) => {
        if (running.current) setDraft((current) => ({ ...current, result: text }))
      }),
    []
  )

  // 다른 화면으로 가면 쓰고 있던 것을 멈춘다.
  useEffect(
    () => () => {
      if (running.current) void api.cancelMail().catch(() => undefined)
    },
    []
  )

  const handleRun = async () => {
    if (!draft.text.trim() || running.current) return
    running.current = true
    setIsRunning(true)
    set({ result: '' })
    try {
      const { text, cancelled } = await api.rewriteMail({
        text: draft.text,
        tone: draft.tone,
        audience: draft.audience,
        length: draft.length,
        language: draft.language,
        note: draft.note
      })
      // 직접 멈춘 경우에는 그때까지 쓴 글을 그대로 둔다.
      if (!cancelled && text !== null) set({ result: text })
    } catch (cause) {
      toast.error(errorMessage(cause))
    } finally {
      running.current = false
      setIsRunning(false)
    }
  }

  const handleCancel = () => {
    // 멈춘 뒤에 오는 글은 받지 않는다.
    running.current = false
    void api.cancelMail().catch((cause: unknown) => toast.error(errorMessage(cause)))
  }

  const sourceLength = draft.text.trim().length

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-baseline gap-3">
        <h1>메일 다듬기</h1>
        <span className="text-muted-foreground">내용을 넣고 말투를 고르면 그 톤에 맞게 다시 씁니다</span>
        <div className="flex-1" />
        <LlmStatusNote />
      </header>

      <div className="flex flex-wrap gap-x-6 gap-y-3 rounded-lg border bg-card px-4 py-3">
        <div className="flex flex-col gap-1.5">
          <span className="text-xs text-muted-foreground">말투</span>
          <Choice label="말투" options={TONES} value={draft.tone} disabled={isRunning} onPick={(tone) => set({ tone })} />
        </div>
        <div className="flex flex-col gap-1.5">
          <span className="text-xs text-muted-foreground">받는 사람</span>
          <Choice
            label="받는 사람"
            options={AUDIENCES}
            value={draft.audience}
            disabled={isRunning}
            onPick={(audience) => set({ audience })}
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <span className="text-xs text-muted-foreground">분량</span>
          <Choice label="분량" options={LENGTHS} value={draft.length} disabled={isRunning} onPick={(length) => set({ length })} />
        </div>
        <div className="flex flex-col gap-1.5">
          <span className="text-xs text-muted-foreground">언어</span>
          <Choice
            label="언어"
            options={LANGUAGES}
            value={draft.language}
            disabled={isRunning}
            onPick={(language) => set({ language })}
          />
        </div>
        <label className="flex min-w-60 flex-1 flex-col gap-1.5">
          <span className="text-xs text-muted-foreground">추가 요청 (선택)</span>
          <Input
            className="h-7"
            placeholder="예: 회신 기한을 강조해 주세요"
            value={draft.note}
            disabled={isRunning}
            onChange={(event) => set({ note: event.target.value })}
            onKeyDown={(event) => {
              // 한글을 조합하는 중의 Enter는 글자를 확정하는 것이다.
              if (event.key === 'Enter' && !event.nativeEvent.isComposing) void handleRun()
            }}
          />
        </label>
      </div>

      <div className="grid min-h-0 flex-1 gap-4 lg:grid-cols-2">
        <section aria-label="원문" className={PANE}>
          <div className={PANE_HEAD}>
            <h3>원문</h3>
            <span className="text-xs text-muted-foreground">{sourceLength > 0 ? `${sourceLength}자` : ''}</span>
            <div className="flex-1" />
            <Button variant="secondary" size="sm" disabled={isRunning || !draft.text} onClick={() => set({ text: '' })}>
              지우기
            </Button>
            {isRunning ? (
              <Button variant="destructive" size="sm" onClick={handleCancel}>
                멈춤
              </Button>
            ) : (
              <Button size="sm" disabled={sourceLength === 0 || !llm?.ok} title="Ctrl+Enter" onClick={() => void handleRun()}>
                이 말투로 바꾸기
              </Button>
            )}
          </div>
          <Textarea
            aria-label="원문"
            className={PANE_TEXT}
            placeholder={'보낼 내용을 편하게 적으세요.\n\n예: 내일 회의 3시로 바꿔주세요. 자료는 금요일까지 주세요.'}
            value={draft.text}
            onChange={(event) => set({ text: event.target.value })}
            onKeyDown={(event) => {
              if (event.key === 'Enter' && event.ctrlKey && llm?.ok) void handleRun()
            }}
          />
        </section>

        <section aria-label="바꾼 글" className={PANE}>
          <div className={PANE_HEAD}>
            <h3>바꾼 글</h3>
            {isRunning && (
              <span role="status" className="rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground">
                쓰는 중…
              </span>
            )}
            <div className="flex-1" />
            <Button
              variant="secondary"
              size="sm"
              disabled={isRunning || !draft.result.trim()}
              title="바꾼 글을 원문 칸으로 옮겨 다른 말투로 한 번 더 바꿉니다"
              onClick={() => set({ text: draft.result, result: '' })}
            >
              원문으로 옮기기
            </Button>
            <Button
              size="sm"
              disabled={isRunning || !draft.result.trim()}
              onClick={() => {
                void navigator.clipboard.writeText(draft.result)
                toast.success('바꾼 글을 복사했습니다.')
              }}
            >
              복사
            </Button>
          </div>
          <Textarea
            aria-label="바꾼 글"
            className={PANE_TEXT}
            placeholder="바꾼 글이 여기에 나옵니다. 직접 고칠 수도 있습니다."
            value={draft.result}
            readOnly={isRunning}
            onChange={(event) => set({ result: event.target.value })}
          />
        </section>
      </div>
    </div>
  )
}
