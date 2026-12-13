import { useEffect, useRef, useState } from 'react'
import Markdown from 'react-markdown'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import { useLlmStatus } from '@/app/useLlmStatus'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { cn } from '@/lib/utils'
import type { RagMessage } from '@/shared/types'
import { ALL, MEETINGS, MEMOS, categoryLabel, mergeMessages } from './labels'

type Props = {
  category: string
  /** 지금 분류에 등록된 문서의 수 */
  docCount: number
  builtins: { meetings: number; memos: number }
}

const BUBBLE = 'max-w-[85%] rounded-lg px-3.5 py-2.5 text-sm leading-relaxed'

/** 고른 분류의 문서에 대해 묻고 답을 받는 채팅. 대화는 분류마다 따로 남는다. */
export function ChatPane({ category, docCount, builtins }: Props) {
  /** 읽어 온 대화와 그 대화의 분류 */
  const [loaded, setLoaded] = useState<{ category: string; list: RagMessage[] }>({ category: '', list: [] })
  const [question, setQuestion] = useState('')
  /** 답을 기다리는 중인 질문과 지금까지 온 답 */
  const [pending, setPending] = useState<{ category: string; question: string; text: string } | null>(null)
  const [openSource, setOpenSource] = useState<string | null>(null)
  const [isClearing, setIsClearing] = useState(false)
  /** 값이 바뀌면 대화를 다시 읽는다. */
  const [reloads, setReloads] = useState(0)
  const isAsking = useRef(false)
  const listRef = useRef<HTMLDivElement>(null)
  const llm = useLlmStatus()

  useEffect(() => {
    let isCurrent = true
    api
      .ragMessages(category)
      .then((list) => isCurrent && setLoaded({ category, list }))
      .catch((cause) => toast.error(errorMessage(cause)))
    return () => {
      isCurrent = false
    }
  }, [category, reloads])

  useEffect(
    () =>
      subscribe<{ category: string; text: string }>('ragProgress', (progress) =>
        setPending((current) => (current && current.category === progress.category ? { ...current, text: progress.text } : current))
      ),
    []
  )

  // 다른 화면으로 가면 쓰던 답을 멈춘다.
  useEffect(
    () => () => {
      if (isAsking.current) void api.ragCancel().catch(() => undefined)
    },
    []
  )

  // 다른 분류의 대화가 잠깐이라도 남아 보이지 않게 한다.
  const messages = loaded.category === category ? loaded.list : []
  const isWaiting = pending !== null && pending.category === category
  const pendingText = pending?.text

  useEffect(() => {
    if (listRef.current) listRef.current.scrollTop = listRef.current.scrollHeight
  }, [messages.length, pendingText, isWaiting])

  /** 지금 고른 범위에서 검색되는 것의 수 (문서 + 자동으로 포함되는 회의록·메모) */
  const searchable =
    category === MEETINGS
      ? builtins.meetings
      : category === MEMOS
        ? builtins.memos
        : docCount + (category === ALL ? builtins.meetings + builtins.memos : 0)
  const isModelReady = llm?.ok ?? false

  /** typed: 입력 칸에 지금 적혀 있는 글 (빠르게 치고 Enter를 눌러도 마지막 글자가 빠지지 않게 칸에서 직접 읽는다) */
  const handleAsk = async (typed: string = question) => {
    const text = typed.trim()
    if (!text || isAsking.current) return
    const scope = category
    isAsking.current = true
    setQuestion('')
    setPending({ category: scope, question: text, text: '' })
    try {
      const result = await api.ragAsk(scope, text)
      if (result.cancelled) {
        // 멈춘 질문은 서버에 남지 않는다. 그사이 다시 읽어 온 목록에 들어 있을 수 있으므로 다시 읽는다.
        setQuestion((current) => current || text)
        setReloads((count) => count + 1)
      } else setLoaded((current) => (current.category === scope ? { ...current, list: mergeMessages(current.list, result.messages) } : current))
    } catch (cause) {
      toast.error(errorMessage(cause))
      setQuestion((current) => current || text)
      setReloads((count) => count + 1)
    } finally {
      isAsking.current = false
      setPending(null)
    }
  }

  const handleClear = async () => {
    setIsClearing(false)
    try {
      await api.ragClear(category)
      setLoaded({ category, list: [] })
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  const sourcesOf = (message: RagMessage) =>
    message.sources.length > 0 && (
      <div className="mt-2.5 flex flex-wrap items-center gap-1.5 border-t pt-2.5">
        <span className="text-xs text-muted-foreground">근거</span>
        {message.sources.map((source) => {
          const key = `${message.id}:${source.n}`
          return (
            <button
              key={key}
              type="button"
              aria-expanded={openSource === key}
              title="눌러서 찾은 대목 보기"
              className={cn(
                'max-w-full truncate rounded-full border px-2.5 py-0.5 text-xs outline-none hover:bg-secondary focus-visible:ring-3 focus-visible:ring-ring/50',
                openSource === key ? 'border-primary bg-primary/10 text-foreground' : 'bg-background text-muted-foreground'
              )}
              onClick={() => setOpenSource(openSource === key ? null : key)}
            >
              [{source.n}] {source.title}
              {source.label && ` · ${source.label}`}
            </button>
          )
        })}
        {message.sources
          .filter((source) => openSource === `${message.id}:${source.n}`)
          .map((source) => (
            <blockquote
              key={source.n}
              className="mt-1 max-h-60 w-full overflow-y-auto rounded-md border-l-2 border-primary bg-background px-3 py-2 text-[13px] leading-relaxed whitespace-pre-wrap text-muted-foreground"
            >
              {source.text}
            </blockquote>
          ))}
      </div>
    )

  // 대화를 다시 읽어 왔을 때 기다리는 질문이 이미 목록에 있으면 두 번 보이지 않게 한다.
  const lastMessage = messages.at(-1)
  const isPendingListed = isWaiting && lastMessage?.role === 'user' && lastMessage.content === pending.question

  return (
    <section aria-label="채팅" className="flex min-h-0 flex-col rounded-lg border bg-card">
      <div className="flex min-h-11 flex-wrap items-center gap-2 border-b px-4 py-1.5">
        <h3>{categoryLabel(category)} 채팅</h3>
        <span className="text-xs text-muted-foreground">
          {category === ALL
            ? '등록한 모든 문서와 회의록, 메모에서 찾습니다'
            : category === MEETINGS
              ? `회의록 ${builtins.meetings}건에서만 찾습니다`
              : category === MEMOS
                ? `메모 ${builtins.memos}건에서만 찾습니다`
                : `이 분류의 문서 ${docCount}건에서만 찾습니다`}
        </span>
        <div className="flex-1" />
        <Button variant="secondary" size="sm" disabled={messages.length === 0 || isWaiting} onClick={() => setIsClearing(true)}>
          대화 지우기
        </Button>
      </div>

      <div ref={listRef} role="log" aria-label="대화" className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto p-4">
        {messages.length === 0 && !isWaiting && (
          <p className="text-sm text-muted-foreground">
            {searchable === 0
              ? '이 범위에 찾을 내용이 없습니다. 먼저 문서를 등록하세요.'
              : category === MEETINGS
                ? '회의록에 대해 물어보세요. 예: "결제 연동 일정은 어떻게 결정됐어?"'
                : category === MEMOS
                  ? '메모에 대해 물어보세요. 예: "와이파이 비밀번호가 뭐였지?"'
                  : '등록한 문서에 대해 물어보세요. 예: "환불 규정이 어떻게 돼?"'}
          </p>
        )}
        {messages.map((message) =>
          message.role === 'user' ? (
            <div key={message.id} data-role="user" className={cn(BUBBLE, 'self-end bg-primary whitespace-pre-wrap text-primary-foreground')}>
              {message.content}
            </div>
          ) : (
            <div key={message.id} data-role="assistant" className={cn(BUBBLE, 'self-start bg-secondary')}>
              <div className="minutes">
                <Markdown>{message.content}</Markdown>
              </div>
              {sourcesOf(message)}
            </div>
          )
        )}
        {isWaiting && (
          <>
            {!isPendingListed && (
              <div data-role="user" className={cn(BUBBLE, 'self-end bg-primary whitespace-pre-wrap text-primary-foreground')}>
                {pending.question}
              </div>
            )}
            <div data-role="pending" role="status" className={cn(BUBBLE, 'self-start bg-secondary')}>
              {pending.text ? (
                <div className="minutes">
                  <Markdown>{pending.text}</Markdown>
                </div>
              ) : (
                <span className="text-muted-foreground">문서에서 찾는 중…</span>
              )}
            </div>
          </>
        )}
      </div>

      <div className="flex items-end gap-2 border-t p-3">
        <Textarea
          aria-label="질문"
          rows={2}
          className="max-h-40 min-h-[3.25rem] flex-1 resize-none"
          placeholder={
            !llm || isModelReady ? '질문을 입력하고 Enter (줄바꿈은 Shift+Enter)' : '글쓰기 모델이 연결되지 않아 답할 수 없습니다'
          }
          value={question}
          disabled={llm !== null && !isModelReady}
          onChange={(event) => setQuestion(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault()
              if (isModelReady && searchable > 0) void handleAsk(event.currentTarget.value)
            }
          }}
        />
        {pending ? (
          <Button variant="destructive" onClick={() => void api.ragCancel().catch(() => undefined)}>
            멈춤
          </Button>
        ) : (
          <Button disabled={!question.trim() || !isModelReady || searchable === 0} onClick={() => void handleAsk()}>
            보내기
          </Button>
        )}
      </div>

      <ConfirmDialog
        open={isClearing}
        title={`${categoryLabel(category)} 채팅 기록을 지울까요?`}
        confirmLabel="지우기"
        isDestructive
        onConfirm={() => void handleClear()}
        onCancel={() => setIsClearing(false)}
      />
    </section>
  )
}
