import { useState, type ReactNode } from 'react'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { addDays, today } from '@/lib/dates'
import { cn } from '@/lib/utils'
import type { Sprint, SprintPatch } from '@/shared/types'

type Props = {
  /** 없으면 새 스프린트 */
  sprint: Sprint | null
  onSave: (patch: SprintPatch) => void
  onDelete?: () => void
  onClose: () => void
}

/** 스프린트를 만들거나 고치는 창. 항목과 규칙은 기존 앱과 같다. */
export function SprintDialog({ sprint, onSave, onDelete, onClose }: Props) {
  const [name, setName] = useState(sprint?.name ?? '')
  const [goal, setGoal] = useState(sprint?.goal ?? '')
  // 새 스프린트는 오늘부터 2주로 잡아 둔다.
  const [startDate, setStartDate] = useState(sprint?.startDate ?? today())
  const [endDate, setEndDate] = useState(sprint?.endDate ?? addDays(today(), 13))
  const canSave = !!name.trim() && !!startDate && !!endDate

  const handleSave = () => {
    if (!canSave) return
    onSave({ name, goal, startDate, endDate })
    onClose()
  }

  return (
    <Dialog open onOpenChange={(next) => !next && onClose()}>
      <DialogContent className="flex max-h-[90vh] flex-col gap-0 p-0 sm:max-w-xl">
        <DialogHeader className="border-b p-6 pb-4">
          <DialogTitle>{sprint ? '스프린트' : '새 스프린트'}</DialogTitle>
          <DialogDescription className="sr-only">스프린트의 이름, 기간, 목표를 적고 저장합니다.</DialogDescription>
        </DialogHeader>

        <div className="grid min-h-0 gap-x-4 gap-y-5 overflow-y-auto p-6 sm:grid-cols-2">
          <Field label="이름" htmlFor="sprint-name" isWide>
            <Input
              id="sprint-name"
              autoFocus
              placeholder="예: 12월 1차 스프린트"
              value={name}
              onChange={(e) => setName(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && !e.nativeEvent.isComposing && handleSave()}
            />
          </Field>
          <Field label="기간 시작일" htmlFor="sprint-start">
            <Input
              id="sprint-start"
              type="date"
              value={startDate}
              max={endDate || undefined}
              onChange={(e) => setStartDate(e.target.value)}
            />
          </Field>
          <Field label="기간 종료일" htmlFor="sprint-end">
            <Input
              id="sprint-end"
              type="date"
              value={endDate}
              min={startDate || undefined}
              onChange={(e) => setEndDate(e.target.value)}
            />
          </Field>
          <Field label="목표 (이번 스프린트에서 이루려는 것)" htmlFor="sprint-goal" isWide>
            <Textarea id="sprint-goal" rows={3} value={goal} onChange={(e) => setGoal(e.target.value)} />
          </Field>
        </div>

        <DialogFooter className="mx-0 mb-0 items-center p-4">
          {sprint && onDelete && (
            <Button
              variant="ghost"
              className="text-destructive hover:text-destructive sm:mr-auto"
              onClick={() => {
                onDelete()
                onClose()
              }}
            >
              삭제
            </Button>
          )}
          <Button variant="secondary" onClick={onClose}>취소</Button>
          <Button disabled={!canSave} onClick={handleSave}>저장</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function Field({
  label,
  htmlFor,
  isWide = false,
  children
}: {
  label: string
  htmlFor: string
  isWide?: boolean
  children: ReactNode
}) {
  return (
    <div className={cn('flex flex-col gap-1.5', isWide && 'sm:col-span-2')}>
      <Label htmlFor={htmlFor} className="text-muted-foreground">{label}</Label>
      {children}
    </div>
  )
}
