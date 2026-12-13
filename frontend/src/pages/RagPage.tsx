import { Mic, StickyNote } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import { LlmStatusNote } from '@/app/LlmStatusNote'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import { ChatPane } from '@/rag/ChatPane'
import { DocDialog, type DocDialogState } from '@/rag/DocDialog'
import {
  ALL,
  DOC_EXTENSIONS,
  MEETINGS,
  MEMOS,
  categoriesOf,
  categoryAfter,
  categoryLabel,
  isBuiltin,
  sizeLabel
} from '@/rag/labels'
import type { RagDoc } from '@/shared/types'

const STORE_KEY = 'onebyone-rag-category'
const PANE = 'flex min-h-0 flex-col rounded-lg border bg-card'
const PANE_HEAD = 'flex min-h-11 items-center gap-2 border-b px-4 py-1.5'
const EMPTY = 'p-4 text-sm text-muted-foreground'

/** 문서를 분류와 함께 등록해 두는 화면. 분류를 골라 질문하면 그 분류의 문서만 찾아서 답한다. */
export function RagPage() {
  const [docs, setDocs] = useState<RagDoc[]>([])
  const [builtins, setBuiltins] = useState({ meetings: 0, memos: 0 })
  const [category, setCategory] = useState(() => localStorage.getItem(STORE_KEY) ?? ALL)
  const [dialog, setDialog] = useState<DocDialogState | null>(null)
  const [isBusy, setIsBusy] = useState(false)
  const [deleting, setDeleting] = useState<RagDoc | null>(null)
  /** 값이 바뀌면 문서 목록을 다시 읽는다. */
  const [reloads, setReloads] = useState(0)
  const picker = useRef<HTMLInputElement>(null)

  useEffect(() => {
    let isCurrent = true
    api
      .ragDocs()
      .then((list) => {
        if (!isCurrent) return
        setDocs(list)
        setCategory((current) => categoryAfter(current, list))
      })
      .catch((cause) => toast.error(errorMessage(cause)))
    api
      .ragBuiltins()
      .then((counts) => isCurrent && setBuiltins(counts))
      .catch(() => undefined)
    return () => {
      isCurrent = false
    }
  }, [reloads])

  // 문서, 회의록, 메모가 바뀌면 수를 다시 센다.
  useEffect(() => {
    const reload = () => setReloads((count) => count + 1)
    const stops = ['ragDocsChanged', 'meetingChanged', 'memosChanged'].map((name) => subscribe(name, reload))
    return () => stops.forEach((stop) => stop())
  }, [])
  useEffect(() => localStorage.setItem(STORE_KEY, category), [category])

  const categories = categoriesOf(docs)
  const shown = category === ALL ? docs : docs.filter((doc) => doc.category === category)

  const handleSubmit = async (values: { title: string; text: string; category: string }) => {
    if (!dialog) return
    setIsBusy(true)
    try {
      if (dialog.mode === 'files') {
        const result = await api.ragAddFiles(dialog.files, values.category)
        if (result.failed.length) {
          const reasons = result.failed.map((failed) => `${failed.file}: ${failed.error}`).join(' / ')
          toast.error(`등록하지 못한 문서 ${result.failed.length}건 — ${reasons}`, { duration: 15000 })
        } else toast.success(`문서 ${result.added.length}건을 등록했습니다.`)
        if (result.added.length) setCategory(values.category)
      } else if (dialog.mode === 'text') {
        await api.ragAddText(values.title, values.text, values.category)
        toast.success('문서를 등록했습니다.')
        setCategory(values.category)
      } else {
        await api.ragUpdateDoc(dialog.doc.id, { title: values.title, category: values.category })
      }
      setReloads((count) => count + 1)
      setDialog(null)
    } catch (cause) {
      toast.error(errorMessage(cause))
    } finally {
      setIsBusy(false)
    }
  }

  const handleDelete = async () => {
    if (!deleting) return
    const doc = deleting
    setDeleting(null)
    try {
      await api.ragDeleteDoc(doc.id)
      setReloads((count) => count + 1)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  const categoryButton = (name: string, count: number, icon?: ReactNode) => (
    <button
      key={name}
      type="button"
      aria-pressed={category === name}
      className={cn(
        'flex h-9 w-full items-center gap-2 rounded-md px-3 text-left text-sm outline-none hover:bg-secondary focus-visible:ring-3 focus-visible:ring-ring/50',
        category === name && 'bg-secondary font-medium'
      )}
      onClick={() => setCategory(name)}
    >
      {icon}
      <span className="min-w-0 flex-1 truncate">{categoryLabel(name)}</span>
      <span className="text-xs text-muted-foreground tabular-nums">{count}</span>
    </button>
  )

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center gap-3">
        <h1>문서 Q&amp;A</h1>
        <span className="text-sm text-muted-foreground">분류를 고르고 질문하면 그 분류의 문서만 찾아서 답합니다</span>
        <div className="flex-1" />
        <span className="text-sm">
          <LlmStatusNote />
        </span>
        <Button variant="secondary" onClick={() => setDialog({ mode: 'text' })}>
          글로 등록
        </Button>
        <Button onClick={() => picker.current?.click()}>+ 문서 등록</Button>
        <input
          ref={picker}
          type="file"
          multiple
          hidden
          aria-label="등록할 문서 고르기"
          accept={DOC_EXTENSIONS.map((extension) => `.${extension}`).join(',')}
          onChange={(event) => {
            const files = [...(event.target.files ?? [])]
            // 같은 파일을 다시 골라도 알 수 있게 비운다.
            event.target.value = ''
            if (files.length) setDialog({ mode: 'files', files })
          }}
        />
      </header>

      <div className="grid min-h-0 flex-1 grid-cols-[220px_minmax(0,1fr)_340px] gap-4">
        <nav aria-label="분류" className={cn(PANE, 'gap-0.5 overflow-y-auto p-2')}>
          <div className="px-3 py-1.5 text-xs font-medium text-muted-foreground">분류</div>
          {categoryButton(ALL, docs.length)}
          {categories.map(([name, count]) => categoryButton(name, count))}
          {docs.length === 0 && <div className={EMPTY}>문서를 등록하면 분류가 여기에 생깁니다.</div>}
          <div
            className="mt-3 px-3 py-1.5 text-xs font-medium text-muted-foreground"
            title="따로 등록하지 않아도 회의록과 메모판의 내용을 찾아 답합니다"
          >
            자동 포함
          </div>
          {categoryButton(MEETINGS, builtins.meetings, <Mic className="size-4 text-muted-foreground" aria-hidden />)}
          {categoryButton(MEMOS, builtins.memos, <StickyNote className="size-4 text-muted-foreground" aria-hidden />)}
        </nav>

        <ChatPane category={category} docCount={shown.length} builtins={builtins} />

        <section aria-label="문서" className={PANE}>
          <div className={PANE_HEAD}>
            <h3>문서</h3>
            <span className="text-xs text-muted-foreground">{shown.length}건</span>
          </div>
          <ul className="min-h-0 flex-1 divide-y overflow-y-auto">
            {isBuiltin(category) && (
              <li className={EMPTY}>
                {category === MEETINGS ? '회의 화면에 있는 회의록' : '메모판에 있는 메모'}이 자동으로 검색됩니다.
                <br />
                따로 등록할 필요가 없고, 내용을 고치면 바로 반영됩니다.
              </li>
            )}
            {!isBuiltin(category) && shown.length === 0 && <li className={EMPTY}>등록된 문서가 없습니다.</li>}
            {shown.map((doc) => (
              <li key={doc.id} className="flex flex-col gap-1.5 px-4 py-3">
                <div className="truncate text-sm font-medium" title={doc.sourceName || doc.title}>
                  {doc.title}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <Badge variant="secondary">{categoryLabel(doc.category)}</Badge>
                  <span className="text-xs text-muted-foreground">
                    {sizeLabel(doc.chars)} · 대목 {doc.chunks}개
                  </span>
                  <div className="flex-1" />
                  <Button variant="secondary" size="sm" onClick={() => setDialog({ mode: 'edit', doc })}>
                    분류 변경
                  </Button>
                  <Button
                    variant="ghost"
                    size="sm"
                    className="text-destructive hover:text-destructive"
                    aria-label={`${doc.title} 삭제`}
                    onClick={() => setDeleting(doc)}
                  >
                    삭제
                  </Button>
                </div>
              </li>
            ))}
          </ul>
        </section>
      </div>

      {dialog && (
        <DocDialog
          state={dialog}
          categories={categories.map(([name]) => name).filter(Boolean)}
          initialCategory={dialog.mode === 'edit' ? dialog.doc.category : category === ALL || isBuiltin(category) ? '' : category}
          isBusy={isBusy}
          onClose={() => setDialog(null)}
          onSubmit={(values) => void handleSubmit(values)}
        />
      )}
      <ConfirmDialog
        open={deleting !== null}
        title={`"${deleting?.title ?? ''}" 문서를 목록에서 삭제할까요?`}
        description="원본 파일은 지워지지 않습니다."
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => void handleDelete()}
        onCancel={() => setDeleting(null)}
      />
    </div>
  )
}
