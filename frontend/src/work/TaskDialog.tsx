import { X } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { PriorityPicker } from '@/components/Priority'
import { Attachments } from '@/components/Attachments'
import { RichText } from '@/components/RichText'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { toLocalInput, today } from '@/lib/dates'
import { cn } from '@/lib/utils'
import type { Sprint, Task, TaskPatch, TaskStatus } from '@/shared/types'
import { SPRINT_STATUS_LABEL, STATUS_LABEL, useWork } from './WorkContext'

type Props = {
  /** 없으면 새 할 일 */
  task: Task | null
  defaults?: TaskPatch
  /** 고를 수 있는 스프린트 목록 */
  sprints?: Sprint[]
  onSave: (patch: TaskPatch) => void
  onDelete?: () => void
  onClose: () => void
}

/** Select는 빈 값을 고를 수 없어서 "없음"을 이 값으로 나타낸다. */
const NO_SPRINT = 'none'

const REMIND_PRESETS = [
  ['10분 뒤', 10],
  ['1시간 뒤', 60],
  ['내일 오전 9시', -1]
] as const

type Item = { key: number; text: string; done: boolean }

/** 하위 할 일 줄을 구분하는 번호. 화면에서만 쓰고 저장하지 않는다. */
let lastItemKey = 0
const newItemKey = (): number => ++lastItemKey

/** 할 일을 만들거나 고치는 창. 항목과 문구는 기존 앱과 같다. */
export function TaskDialog({ task, defaults, sprints = [], onSave, onDelete, onClose }: Props) {
  const work = useWork()
  const [sprintId, setSprintId] = useState<number | null>(task?.sprintId ?? defaults?.sprintId ?? null)
  const [points, setPoints] = useState(String(task?.points ?? defaults?.points ?? ''))
  const [title, setTitle] = useState(task?.title ?? defaults?.title ?? '')
  const [notes, setNotes] = useState(task?.notes ?? defaults?.notes ?? '')
  const [status, setStatus] = useState<TaskStatus>(task?.status ?? defaults?.status ?? 'todo')
  const [startDate, setStartDate] = useState(task?.startDate ?? defaults?.startDate ?? '')
  const [dueDate, setDueDate] = useState(task?.dueDate ?? defaults?.dueDate ?? '')
  const [startTime, setStartTime] = useState(task?.startTime ?? defaults?.startTime ?? '')
  const [endTime, setEndTime] = useState(task?.endTime ?? defaults?.endTime ?? '')
  /** 알림 시각 (이 PC의 시각, YYYY-MM-DDTHH:MM) */
  const [remindAt, setRemindAt] = useState(task?.remindAt ? toLocalInput(task.remindAt) : '')
  const [assignee, setAssignee] = useState(task?.assignee ?? defaults?.assignee ?? '')
  const [priority, setPriority] = useState(task?.priority ?? defaults?.priority ?? 0)
  const [tags, setTags] = useState((task?.tags ?? defaults?.tags ?? []).join(', '))
  const [checklist, setChecklist] = useState<Item[]>(() =>
    (task?.checklist ?? defaults?.checklist ?? []).map((item) => ({ ...item, key: newItemKey() }))
  )
  const [newItem, setNewItem] = useState('')

  const tagList = (): string[] =>
    tags
      .split(/[,\s]+/)
      .map((t) => t.replace(/^#+/, '').trim())
      .filter(Boolean)

  /** 적다 만 하위 할 일도 저장할 때 함께 넣는다. */
  const fullChecklist = (): Item[] =>
    newItem.trim() ? [...checklist, { key: newItemKey(), text: newItem.trim(), done: false }] : checklist

  const handleAddItem = () => {
    if (!newItem.trim()) return
    setChecklist(fullChecklist())
    setNewItem('')
  }

  const handleSave = () => {
    if (!title.trim()) return
    // 시작일이 종료일보다 늦게 입력되면 서로 바꿔 저장한다.
    const [from, initialTo] = startDate && dueDate && startDate > dueDate ? [dueDate, startDate] : [startDate, dueDate]
    // 시각만 적고 날짜를 비웠으면 오늘 할 일로 본다.
    const to = startTime && !from && !initialTo ? today() : initialTo
    // 끝 시각이 시작 시각보다 이르면 끝 시각은 버린다.
    const until = startTime && endTime && endTime > startTime ? endTime : null
    const estimate = points.trim() === '' ? null : Math.max(0, Math.min(999, Math.round(Number(points)) || 0))
    onSave({
      title,
      notes,
      status,
      startDate: from || null,
      dueDate: to || null,
      startTime: startTime || null,
      endTime: startTime ? until : null,
      remindAt: remindAt ? new Date(remindAt).toISOString() : null,
      assignee,
      priority,
      sprintId,
      points: estimate,
      tags: tagList(),
      checklist: fullChecklist().map(({ text, done }) => ({ text, done }))
    })
    onClose()
  }

  const handlePreset = (minutes: number) => {
    const at = new Date()
    if (minutes < 0) {
      at.setDate(at.getDate() + 1)
      at.setHours(9, 0, 0, 0)
    } else at.setMinutes(at.getMinutes() + minutes, 0, 0)
    setRemindAt(toLocalInput(at.toISOString()))
  }

  const doneCount = checklist.filter((item) => item.done).length

  return (
    <Dialog open onOpenChange={(next) => !next && onClose()}>
      <DialogContent className="flex max-h-[90vh] flex-col gap-0 p-0 sm:max-w-3xl">
        <DialogHeader className="border-b p-6 pb-4">
          <DialogTitle>{task ? '할 일' : '새 할 일'}</DialogTitle>
          <DialogDescription className="sr-only">할 일의 내용을 적고 저장합니다.</DialogDescription>
        </DialogHeader>

        <div className="grid min-h-0 gap-x-4 gap-y-5 overflow-y-auto p-6 sm:grid-cols-2">
          <Field label="제목" htmlFor="task-title" isWide>
            <Input
              id="task-title"
              autoFocus
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              onKeyDown={(event) => event.key === 'Enter' && !event.nativeEvent.isComposing && handleSave()}
            />
          </Field>
          <Field label="상태" htmlFor="task-status">
            <Select value={status} onValueChange={(value) => setStatus(value as TaskStatus)}>
              <SelectTrigger id="task-status" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {(Object.keys(STATUS_LABEL) as TaskStatus[]).map((s) => (
                  <SelectItem key={s} value={s}>{STATUS_LABEL[s]}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Field>
          <Field label="담당자" htmlFor="task-assignee">
            <Input id="task-assignee" value={assignee} onChange={(event) => setAssignee(event.target.value)} />
          </Field>
          <Field label="기간 시작일" htmlFor="task-start-date">
            <Input
              id="task-start-date"
              type="date"
              value={startDate}
              max={dueDate || undefined}
              onChange={(event) => setStartDate(event.target.value)}
            />
          </Field>
          <Field label="기간 종료일 (기한)" htmlFor="task-due-date">
            <Input
              id="task-due-date"
              type="date"
              value={dueDate}
              min={startDate || undefined}
              onChange={(event) => setDueDate(event.target.value)}
            />
          </Field>
          <Field
            label="시각 (하루짜리 할 일에 적으면 주간·일간 달력의 그 시간대에 놓입니다)"
            htmlFor="task-start-time"
            isWide
          >
            <div className="flex flex-wrap items-center gap-2">
              <Input
                id="task-start-time"
                type="time"
                className="w-36"
                title="시작 시각"
                value={startTime}
                onChange={(event) => setStartTime(event.target.value)}
              />
              <span className="text-muted-foreground">~</span>
              <Input
                type="time"
                className="w-36"
                title="끝 시각"
                aria-label="끝 시각"
                value={endTime}
                disabled={!startTime}
                onChange={(event) => setEndTime(event.target.value)}
              />
              {startTime && (
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => {
                    setStartTime('')
                    setEndTime('')
                  }}
                >
                  시각 지우기
                </Button>
              )}
            </div>
          </Field>
          <Field
            label="알림 (이 시각이 되면 알림이 뜨고, 완료할 때까지 30분마다 다시 뜹니다. 이 화면이 열려 있어야 합니다)"
            htmlFor="task-remind"
            isWide
          >
            <div className="flex flex-wrap items-center gap-2">
              <Input
                id="task-remind"
                type="datetime-local"
                className="w-56"
                value={remindAt}
                onChange={(event) => setRemindAt(event.target.value)}
              />
              {REMIND_PRESETS.map(([label, minutes]) => (
                <Button key={label} variant="secondary" size="sm" onClick={() => handlePreset(minutes)}>
                  {label}
                </Button>
              ))}
              {remindAt && (
                <Button variant="secondary" size="sm" onClick={() => setRemindAt('')}>
                  알림 지우기
                </Button>
              )}
            </div>
          </Field>
          <Field label="스프린트" htmlFor="task-sprint">
            <Select
              value={sprintId === null ? NO_SPRINT : String(sprintId)}
              onValueChange={(value) => setSprintId(value === NO_SPRINT ? null : Number(value))}
            >
              <SelectTrigger id="task-sprint" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={NO_SPRINT}>없음 (백로그)</SelectItem>
                {sprints
                  .filter((s) => s.status !== 'done' || s.id === sprintId)
                  .map((s) => (
                    <SelectItem key={s.id} value={String(s.id)}>
                      {s.name} · {SPRINT_STATUS_LABEL[s.status]}
                    </SelectItem>
                  ))}
              </SelectContent>
            </Select>
          </Field>
          <Field label="포인트 (일의 크기 어림값)" htmlFor="task-points">
            <Input
              id="task-points"
              type="number"
              min={0}
              max={999}
              placeholder="비우면 1로 계산"
              value={points}
              onChange={(event) => setPoints(event.target.value)}
            />
          </Field>
          <Group label="중요도 색 (목록과 칸반에 이 색으로 표시됩니다. 고른 색을 다시 누르면 색 없음)">
            <PriorityPicker value={priority} onChange={setPriority} />
          </Group>
          <Field label="태그 (쉼표나 빈칸으로 구분. 프로젝트·고객사별로 걸러 볼 때 씁니다)" htmlFor="task-tags" isWide>
            <Input
              id="task-tags"
              value={tags}
              placeholder="예: 결제연동, 한빛물류"
              onChange={(event) => setTags(event.target.value)}
            />
          </Field>
          <Group label={`하위 할 일${checklist.length > 0 ? ` (${doneCount}/${checklist.length})` : ''}`}>
            <div className="flex flex-col gap-2">
              {checklist.map((item) => (
                <div key={item.key} className="flex items-center gap-2">
                  <Checkbox
                    aria-label={`"${item.text}" 완료`}
                    checked={item.done}
                    onCheckedChange={(value) =>
                      setChecklist((list) => list.map((x) => (x.key === item.key ? { ...x, done: value === true } : x)))
                    }
                  />
                  <Input
                    aria-label="하위 할 일 내용"
                    className={cn(item.done && 'text-muted-foreground line-through')}
                    value={item.text}
                    onChange={(event) =>
                      setChecklist((list) => list.map((x) => (x.key === item.key ? { ...x, text: event.target.value } : x)))
                    }
                  />
                  <Button
                    variant="ghost"
                    size="icon-sm"
                    title="이 항목 삭제"
                    aria-label={`"${item.text}" 삭제`}
                    onClick={() => setChecklist((list) => list.filter((x) => x.key !== item.key))}
                  >
                    <X />
                  </Button>
                </div>
              ))}
              <Input
                aria-label="새 하위 할 일"
                placeholder="하위 할 일을 입력하고 Enter"
                value={newItem}
                onChange={(event) => setNewItem(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
                    event.preventDefault()
                    handleAddItem()
                  }
                }}
              />
            </div>
          </Group>
          <Group label="메모">
            <RichText label="메모" value={notes} onChange={setNotes} placeholder="자세한 내용을 적어 두세요" />
          </Group>
          {task && (
            <Group label="첨부 파일">
              <Attachments kind="task" ownerId={task.id} />
            </Group>
          )}
          {task?.meetingId && (
            <p className="text-muted-foreground sm:col-span-2">
              회의록에서 만든 할 일입니다:{' '}
              <Link
                to={`/meetings/${task.meetingId}`}
                className="text-primary underline-offset-4 hover:underline"
                onClick={onClose}
              >
                {task.meetingTitle ?? '회의 보기'}
              </Link>
            </p>
          )}
        </div>

        <DialogFooter className="mx-0 mb-0 items-center p-4">
          {task && onDelete && (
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
          {task && !task.memoId && (
            <Button
              variant="secondary"
              title="메모판에 메모지로 붙입니다. 붙인 뒤에는 메모지와 할 일의 내용이 함께 바뀝니다."
              onClick={() => {
                handleSave()
                void work.taskToMemo(task.id)
              }}
            >
              메모지로 붙이기
            </Button>
          )}
          {task?.memoId && <span className="text-xs text-muted-foreground">메모지와 연결됨</span>}
          <Button variant="secondary" onClick={onClose}>취소</Button>
          <Button disabled={!title.trim()} onClick={handleSave}>저장</Button>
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

/** 입력 칸 하나가 아니라 여러 부품으로 된 항목 */
function Group({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div role="group" aria-label={label} className="flex flex-col gap-1.5 sm:col-span-2">
      <span className="text-sm font-medium text-muted-foreground">{label}</span>
      {children}
    </div>
  )
}
