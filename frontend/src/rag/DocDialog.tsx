import { useState } from 'react'
import { Choice } from '@/components/Choice'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import type { RagDoc } from '@/shared/types'

export type DocDialogState = { mode: 'files'; files: File[] } | { mode: 'text' } | { mode: 'edit'; doc: RagDoc }

type Props = {
  state: DocDialogState
  /** 이미 있는 분류의 이름 (미분류 제외) */
  categories: string[]
  initialCategory: string
  isBusy: boolean
  onClose: () => void
  onSubmit: (values: { title: string; text: string; category: string }) => void
}

/** 문서를 등록하거나 분류를 바꿀 때 분류를 정하는 창. 항목과 문구는 기존 앱과 같다. */
export function DocDialog({ state, categories, initialCategory, isBusy, onClose, onSubmit }: Props) {
  const [category, setCategory] = useState(initialCategory)
  const [title, setTitle] = useState(state.mode === 'edit' ? state.doc.title : '')
  const [text, setText] = useState('')
  const isReady = state.mode !== 'text' || text.trim().length > 0
  const names = state.mode === 'files' ? state.files.map((file) => file.name) : []

  const handleSubmit = () => {
    if (isReady && !isBusy) onSubmit({ title, text, category: category.trim() })
  }

  return (
    <Dialog open onOpenChange={(next) => !next && !isBusy && onClose()}>
      <DialogContent className="flex max-h-[90vh] flex-col gap-0 p-0 sm:max-w-xl">
        <DialogHeader className="border-b p-6 pb-4">
          <DialogTitle>
            {state.mode === 'files' ? `문서 등록 (${names.length}건)` : state.mode === 'text' ? '글로 등록' : '문서 정보'}
          </DialogTitle>
          <DialogDescription className="sr-only">문서의 분류를 정합니다.</DialogDescription>
        </DialogHeader>

        <div className="flex min-h-0 flex-col gap-5 overflow-y-auto p-6">
          {state.mode === 'files' && (
            <ul aria-label="등록할 파일" className="list-disc pl-5 text-sm text-muted-foreground">
              {names.slice(0, 8).map((name, index) => (
                <li key={index} className="break-all">
                  {name}
                </li>
              ))}
              {names.length > 8 && <li>… 외 {names.length - 8}건</li>}
            </ul>
          )}
          {state.mode !== 'files' && (
            <div className="grid gap-2">
              <Label htmlFor="rag-title">제목{state.mode === 'text' && ' (비우면 첫 줄을 씁니다)'}</Label>
              <Input id="rag-title" value={title} onChange={(event) => setTitle(event.target.value)} />
            </div>
          )}
          <div className="grid gap-2">
            <Label htmlFor="rag-category">분류 (새 이름을 적으면 분류가 만들어집니다. 비우면 미분류)</Label>
            <Input
              id="rag-category"
              autoFocus
              list="rag-category-list"
              placeholder="예: 인사 규정, 계약서, 제품 매뉴얼"
              value={category}
              onChange={(event) => setCategory(event.target.value)}
              onKeyDown={(event) =>
                event.key === 'Enter' && !event.nativeEvent.isComposing && state.mode !== 'text' && handleSubmit()
              }
            />
            <datalist id="rag-category-list">
              {categories.map((name) => (
                <option key={name} value={name} />
              ))}
            </datalist>
            {categories.length > 0 && (
              <Choice
                label="있는 분류에서 고르기"
                options={categories.map((name) => [name, name] as const)}
                value={category.trim()}
                onPick={setCategory}
              />
            )}
          </div>
          {state.mode === 'text' && (
            <div className="grid gap-2">
              <Label htmlFor="rag-text">내용</Label>
              <Textarea
                id="rag-text"
                className="max-h-[40vh] min-h-52"
                value={text}
                placeholder="문서로 등록할 내용을 붙여 넣으세요."
                onChange={(event) => setText(event.target.value)}
              />
            </div>
          )}
        </div>

        <DialogFooter className="mx-0 mb-0 p-4">
          <Button variant="secondary" disabled={isBusy} onClick={onClose}>
            취소
          </Button>
          <Button disabled={!isReady || isBusy} onClick={handleSubmit}>
            {isBusy ? '등록하는 중…' : state.mode === 'edit' ? '저장' : '등록'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
