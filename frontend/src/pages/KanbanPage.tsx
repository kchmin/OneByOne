import {
  DndContext,
  DragOverlay,
  KeyboardSensor,
  PointerSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
  type DragMoveEvent
} from '@dnd-kit/core'
import { ListChecks, Trash2 } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { PriorityDot } from '@/components/Priority'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { rangeLabel, today } from '@/lib/dates'
import { priorityEdge } from '@/lib/priority'
import { cn } from '@/lib/utils'
import type { Task, TaskStatus } from '@/shared/types'
import { cardsOf, COLUMNS, dropIndex, positionAt } from '@/work/kanban'
import { TaskDialog } from '@/work/TaskDialog'
import { STATUS_LABEL, useWork } from '@/work/WorkContext'

/** 놓을 자리: 어느 칸의 몇 번째 카드 앞인지 */
type Target = { status: TaskStatus; index: number }

const COLUMN_HEAD: Record<TaskStatus, string> = {
  todo: 'text-muted-foreground',
  doing: 'text-primary',
  done: 'text-success'
}

const isStatus = (value: unknown): value is TaskStatus => COLUMNS.includes(value as TaskStatus)

/** 칸반 보드. 카드를 끌어서 상태와 순서를 바꾼다. */
export function KanbanPage() {
  const work = useWork()
  const [editingId, setEditingId] = useState<number | null>(null)
  const [deleting, setDeleting] = useState<Task | null>(null)
  const [dragId, setDragId] = useState<number | null>(null)
  const [target, setTarget] = useState<Target | null>(null)
  const [adding, setAdding] = useState<Partial<Record<TaskStatus, string>>>({})
  const now = today()

  // 조금 끌어야 옮기기가 시작된다. 그냥 누르면 편집 창이 열린다.
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 6 } }),
    // 키보드로는 스페이스로 집고 놓는다. Enter는 편집 창을 여는 데 쓴다.
    useSensor(KeyboardSensor, { keyboardCodes: { start: ['Space'], cancel: ['Escape'], end: ['Space'] } })
  )

  const editing = work.tasks.find((t) => t.id === editingId) ?? null
  const dragging = work.tasks.find((t) => t.id === dragId) ?? null

  const handleDragMove = (event: DragMoveEvent) => {
    const status = event.over?.id
    if (!isStatus(status)) {
      setTarget(null)
      return
    }
    // 끌고 있는 카드의 가운데 높이가 어느 카드의 위쪽 절반에 있는지로 끼워 넣을 자리를 정한다.
    const moved = event.active.rect.current.translated
    const column = document.querySelector(`[data-column="${status}"]`)
    if (!moved || !column) return
    const boxes = [...column.querySelectorAll<HTMLElement>('[data-card]:not([data-dragging])')].map((card) =>
      card.getBoundingClientRect()
    )
    const index = dropIndex(boxes, moved.top + moved.height / 2)
    setTarget((current) => (current?.status === status && current.index === index ? current : { status, index }))
  }

  const handleDragEnd = (event: DragEndEvent) => {
    const id = Number(event.active.id)
    const status = event.over?.id
    if (isStatus(status)) {
      const others = cardsOf(work.tasks, status).filter((t) => t.id !== id)
      const index = target?.status === status ? target.index : others.length
      void work.patchTask(id, { status, position: positionAt(others, index) })
    }
    setDragId(null)
    setTarget(null)
  }

  const handleAdd = (status: TaskStatus) => {
    const title = adding[status]?.trim()
    if (!title) return
    void work.addTask({ title, status })
    setAdding((current) => ({ ...current, [status]: '' }))
  }

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-baseline gap-3">
        <h1>칸반 보드</h1>
        <span className="text-muted-foreground">카드를 끌어서 상태를 바꿉니다</span>
      </header>

      <DndContext
        sensors={sensors}
        onDragStart={(event) => setDragId(Number(event.active.id))}
        onDragMove={handleDragMove}
        onDragEnd={handleDragEnd}
        onDragCancel={() => {
          setDragId(null)
          setTarget(null)
        }}
      >
        <div className="grid min-h-0 flex-1 grid-cols-3 gap-4">
          {COLUMNS.map((status) => {
            const cards = cardsOf(work.tasks, status)
            const visible = cards.filter((t) => t.id !== dragId)
            return (
              <Column key={status} status={status} isOver={target?.status === status}>
                <div className={cn('flex items-center gap-2 px-1 font-semibold', COLUMN_HEAD[status])}>
                  <span>{STATUS_LABEL[status]}</span>
                  <span className="text-xs font-normal text-muted-foreground">{cards.length}</span>
                </div>
                <div className="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto">
                  {cards.map((t) => {
                    const slot = visible.indexOf(t)
                    return (
                      <div key={t.id} className="flex flex-col gap-2">
                        {target?.status === status && target.index === slot && slot >= 0 && <DropLine />}
                        <Card
                          task={t}
                          isDone={status === 'done'}
                          isOverdue={status !== 'done' && !!t.dueDate && t.dueDate < now}
                          isDragging={t.id === dragId}
                          onOpen={() => setEditingId(t.id)}
                          onDelete={() => setDeleting(t)}
                        />
                      </div>
                    )
                  })}
                  {target?.status === status && target.index >= visible.length && <DropLine />}
                </div>
                <Input
                  aria-label={`${STATUS_LABEL[status]} 칸에 추가`}
                  placeholder="할 일을 입력하고 Enter"
                  value={adding[status] ?? ''}
                  onChange={(event) => setAdding((current) => ({ ...current, [status]: event.target.value }))}
                  onKeyDown={(event) => event.key === 'Enter' && !event.nativeEvent.isComposing && handleAdd(status)}
                  onBlur={() => handleAdd(status)}
                />
              </Column>
            )
          })}
        </div>
        <DragOverlay>{dragging && <CardFace task={dragging} isDone={dragging.status === 'done'} isOverdue={false} />}</DragOverlay>
      </DndContext>

      {editing && (
        <TaskDialog
          key={editing.id}
          task={editing}
          sprints={work.sprints}
          onSave={(patch) => void work.patchTask(editing.id, patch)}
          onDelete={() => void work.removeTask(editing.id)}
          onClose={() => setEditingId(null)}
        />
      )}
      <ConfirmDialog
        open={deleting !== null}
        title={`"${deleting?.title ?? ''}" 할 일을 삭제할까요?`}
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => {
          if (deleting) void work.removeTask(deleting.id)
          setDeleting(null)
        }}
        onCancel={() => setDeleting(null)}
      />
    </div>
  )
}

function Column({ status, isOver, children }: { status: TaskStatus; isOver: boolean; children: ReactNode }) {
  const { setNodeRef } = useDroppable({ id: status })
  return (
    <section
      ref={setNodeRef}
      data-column={status}
      aria-label={STATUS_LABEL[status]}
      className={cn('flex min-h-0 flex-col gap-3 rounded-lg border bg-surface-2 p-3', isOver && 'border-ring')}
    >
      {children}
    </section>
  )
}

function DropLine() {
  return <div data-drop-line className="h-0.5 rounded-full bg-primary" />
}

type CardProps = {
  task: Task
  isDone: boolean
  isOverdue: boolean
  isDragging: boolean
  onOpen: () => void
  onDelete: () => void
}

function Card({ task, isDone, isOverdue, isDragging, onOpen, onDelete }: CardProps) {
  const { attributes, listeners, setNodeRef } = useDraggable({ id: task.id })
  return (
    <div
      ref={setNodeRef}
      data-card={task.id}
      data-dragging={isDragging ? '' : undefined}
      className={cn('group relative', isDragging && 'opacity-30')}
      {...attributes}
      {...listeners}
      aria-label={`${task.title}. 눌러서 고치거나, 끌어서 옮깁니다.`}
      onClick={onOpen}
      onKeyDown={(event) => {
        // 스페이스는 끌어 옮기기에 쓰이므로, Enter로 편집 창을 연다.
        if (event.key === 'Enter' && event.target === event.currentTarget && !isDragging) onOpen()
        listeners?.onKeyDown?.(event)
      }}
    >
      <CardFace task={task} isDone={isDone} isOverdue={isOverdue} />
      <Button
        variant="ghost"
        size="icon-xs"
        title="삭제"
        aria-label={`"${task.title}" 삭제`}
        className="absolute top-1.5 right-1.5 text-muted-foreground opacity-0 group-hover:opacity-100 focus-visible:opacity-100"
        // 버튼을 잡고 끌어도 카드가 끌려가지 않게 한다.
        onPointerDown={(event) => event.stopPropagation()}
        onKeyDown={(event) => event.stopPropagation()}
        onClick={(event) => {
          // 카드를 누른 것으로 처리되어 편집 창이 열리지 않게 한다.
          event.stopPropagation()
          onDelete()
        }}
      >
        <Trash2 />
      </Button>
    </div>
  )
}

/** 카드의 겉모습. 끌고 있는 동안 마우스를 따라다니는 것도 이것이다. */
function CardFace({ task, isDone, isOverdue }: { task: Task; isDone: boolean; isOverdue: boolean }) {
  const hasMeta =
    task.startDate || task.dueDate || task.assignee || task.meetingId || task.tags.length > 0 || task.checklist.length > 0
  return (
    <div
      className={cn(
        'flex cursor-grab flex-col gap-2 rounded-md border bg-card p-3 hover:border-border-strong',
        priorityEdge(task.priority)
      )}
    >
      <div className={cn('flex items-center gap-2 pr-6', isDone && 'text-muted-foreground line-through')}>
        <PriorityDot priority={task.priority} />
        <span className="min-w-0 break-words">{task.title}</span>
      </div>
      {hasMeta && (
        <div className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
          {task.checklist.length > 0 && (
            <Chip title="하위 할 일">
              <ListChecks className="size-3" />
              {task.checklist.filter((item) => item.done).length}/{task.checklist.length}
            </Chip>
          )}
          {task.tags.map((tag) => (
            <Chip key={tag}>#{tag}</Chip>
          ))}
          {(task.startDate || task.dueDate) && (
            <span className={cn(isOverdue && 'text-destructive')}>{rangeLabel(task.startDate, task.dueDate)}</span>
          )}
          {task.assignee && <Chip>{task.assignee}</Chip>}
          {task.meetingId && <Chip>회의</Chip>}
        </div>
      )}
    </div>
  )
}

function Chip({ title, children }: { title?: string; children: ReactNode }) {
  return (
    <span title={title} className="flex items-center gap-1 rounded-sm bg-secondary px-1.5 py-0.5">
      {children}
    </span>
  )
}
