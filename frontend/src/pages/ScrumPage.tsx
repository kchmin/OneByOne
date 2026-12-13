import {
  DndContext,
  DragOverlay,
  KeyboardSensor,
  PointerSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent
} from '@dnd-kit/core'
import { Plus } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { PriorityDot } from '@/components/Priority'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { rangeLabel, today } from '@/lib/dates'
import { priorityEdge } from '@/lib/priority'
import { cn } from '@/lib/utils'
import type { Task, TaskStatus } from '@/shared/types'
import { Burndown } from '@/work/Burndown'
import { DailyScrum } from '@/work/DailyScrum'
import { COLUMNS } from '@/work/kanban'
import { backlogOf, pickSprint, pointsSum, remainingLabel, sprintProgress, sprintTasksOf } from '@/work/scrum'
import { SprintDialog } from '@/work/SprintDialog'
import { ProgressBar } from '@/work/SprintSummary'
import { TaskDialog } from '@/work/TaskDialog'
import { pointsOf, SPRINT_STATUS_LABEL, STATUS_LABEL, useWork } from '@/work/WorkContext'

/** 카드를 놓을 수 있는 칸 */
type Zone = 'backlog' | TaskStatus
const ZONES: Zone[] = ['backlog', ...COLUMNS]
const isZone = (value: unknown): value is Zone => ZONES.includes(value as Zone)

const TABS = [
  ['board', '스프린트 보드'],
  ['daily', '데일리 스크럼']
] as const

const COLUMN_HEAD: Record<Zone, string> = {
  backlog: 'text-warning',
  todo: 'text-muted-foreground',
  doing: 'text-primary',
  done: 'text-success'
}

/** 스크럼: 스프린트 보드(백로그의 할 일을 스프린트에 끌어다 놓고 상태를 옮긴다)와 데일리 스크럼 기록 */
export function ScrumPage() {
  const work = useWork()
  // 검색에서 데일리 스크럼을 고르면 주소에 ?daily=날짜가 붙어 온다. 그 날짜의 기록을 연다.
  const [searchParams] = useSearchParams()
  const dailyDate = searchParams.get('daily')
  const [tab, setTab] = useState<(typeof TABS)[number][0]>(dailyDate ? 'daily' : 'board')
  // 이 화면을 보고 있는 중에 검색에서 다른 기록을 골라도 그 기록으로 간다.
  const [shownDaily, setShownDaily] = useState(dailyDate)
  if (shownDaily !== dailyDate) {
    setShownDaily(dailyDate)
    if (dailyDate) setTab('daily')
  }
  const [sprintId, setSprintId] = useState<number | null>(null)
  const [sprintDialog, setSprintDialog] = useState<'new' | 'edit' | null>(null)
  const [confirming, setConfirming] = useState<'finish' | 'delete' | null>(null)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [dragId, setDragId] = useState<number | null>(null)
  const [adding, setAdding] = useState<Partial<Record<'backlog' | 'todo', string>>>({})
  const now = today()

  // 조금 끌어야 옮기기가 시작된다. 그냥 누르면 편집 창이 열린다.
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 6 } }),
    useSensor(KeyboardSensor, { keyboardCodes: { start: ['Space'], cancel: ['Escape'], end: ['Space'] } })
  )

  const sprint = pickSprint(work.sprints, sprintId)
  const backlog = backlogOf(work.tasks)
  const sprintTasks = sprint ? sprintTasksOf(work.tasks, sprint.id) : []
  const progress = sprintProgress(sprintTasks)
  /** 종료한 스프린트에는 할 일을 넣거나 옮길 수 없다. */
  const isOpen = sprint !== null && sprint.status !== 'done'
  const editing = work.tasks.find((t) => t.id === editingId) ?? null
  const dragging = work.tasks.find((t) => t.id === dragId) ?? null

  const handleDragEnd = (event: DragEndEvent) => {
    const id = Number(event.active.id)
    const zone = event.over?.id
    setDragId(null)
    if (!isZone(zone)) return
    if (zone === 'backlog') void work.patchTask(id, { sprintId: null })
    else if (sprint && isOpen) void work.patchTask(id, { sprintId: sprint.id, status: zone })
  }

  const handleAdd = (key: 'backlog' | 'todo') => {
    const title = adding[key]?.trim()
    if (!title) return
    void work.addTask(key === 'backlog' || !sprint ? { title } : { title, sprintId: sprint.id })
    setAdding((current) => ({ ...current, [key]: '' }))
  }

  const handleFinish = async () => {
    if (!sprint) return
    const moved = await work.completeSprint(sprint.id)
    if (moved === null) return
    toast.success(moved ? `스프린트를 종료했습니다. 할 일 ${moved}건이 백로그로 돌아갔습니다.` : '스프린트를 종료했습니다.')
  }

  const renderCard = (task: Task) => (
    <Card
      key={task.id}
      task={task}
      isOverdue={task.status !== 'done' && !!task.dueDate && task.dueDate < now}
      isDragging={task.id === dragId}
      onOpen={() => setEditingId(task.id)}
    />
  )

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center gap-2">
        <h1>스크럼</h1>
        {work.sprints.length > 0 && sprint && (
          <Select value={String(sprint.id)} onValueChange={(value) => setSprintId(Number(value))}>
            <SelectTrigger aria-label="스프린트 고르기" className="w-auto max-w-72">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {work.sprints.map((s) => (
                <SelectItem key={s.id} value={String(s.id)}>
                  {s.name} · {SPRINT_STATUS_LABEL[s.status]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
        {sprint && (
          <span className="text-muted-foreground" data-sprint-period>
            {rangeLabel(sprint.startDate, sprint.endDate)} · {remainingLabel(sprint, now)}
          </span>
        )}
        <div className="ml-auto flex flex-wrap items-center gap-2">
          <div role="tablist" aria-label="보기" className="flex gap-1 rounded-md bg-secondary p-1">
            {TABS.map(([key, label]) => (
              <button
                key={key}
                type="button"
                role="tab"
                aria-selected={tab === key}
                className={cn(
                  'h-7 rounded-sm px-3 text-[13px] text-muted-foreground',
                  tab === key && 'bg-background text-foreground shadow-sm'
                )}
                onClick={() => setTab(key)}
              >
                {label}
              </button>
            ))}
          </div>
          {sprint && (
            <Button variant="secondary" onClick={() => setSprintDialog('edit')}>
              수정
            </Button>
          )}
          {sprint?.status === 'planned' && (
            <Button onClick={() => void work.patchSprint(sprint.id, { status: 'active' })}>스프린트 시작</Button>
          )}
          {sprint?.status === 'active' && (
            <Button variant="destructive" onClick={() => setConfirming('finish')}>
              스프린트 종료
            </Button>
          )}
          <Button variant="secondary" onClick={() => setSprintDialog('new')}>
            <Plus />
            새 스프린트
          </Button>
        </div>
      </header>

      {!work.isLoaded ? null : tab === 'daily' ? (
        <DailyScrum key={dailyDate ?? ''} sprint={sprint} initialDate={dailyDate ?? undefined} />
      ) : !sprint ? (
        <div className="flex flex-1 flex-col items-center justify-center gap-3 text-center">
          <h2>스프린트를 만들어 보세요</h2>
          <p className="text-muted-foreground">기간과 목표를 정하고, 백로그의 할 일을 스프린트에 끌어다 놓으면 됩니다.</p>
          <Button onClick={() => setSprintDialog('new')}>
            <Plus />
            새 스프린트
          </Button>
        </div>
      ) : (
        <DndContext
          sensors={sensors}
          onDragStart={(event) => setDragId(Number(event.active.id))}
          onDragEnd={handleDragEnd}
          onDragCancel={() => setDragId(null)}
        >
          <div className="scrum-board">
            <Column zone="backlog" label="백로그">
              <ColumnHead zone="backlog" label="백로그" count={String(backlog.length)} />
              <div className="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto">
                {backlog.length === 0 && (
                  <p className="px-1 py-3 text-center text-muted-foreground">스프린트에 넣지 않은 할 일이 여기에 모입니다.</p>
                )}
                {backlog.map(renderCard)}
              </div>
              <Input
                aria-label="백로그에 추가"
                placeholder="백로그에 넣을 할 일을 입력하고 Enter"
                value={adding.backlog ?? ''}
                onChange={(event) => setAdding((current) => ({ ...current, backlog: event.target.value }))}
                onKeyDown={(event) => event.key === 'Enter' && !event.nativeEvent.isComposing && handleAdd('backlog')}
                onBlur={() => handleAdd('backlog')}
              />
            </Column>

            {COLUMNS.map((status) => {
              const cards = sprintTasks.filter((t) => t.status === status)
              return (
                <Column key={status} zone={status} label={STATUS_LABEL[status]} isDisabled={!isOpen}>
                  <ColumnHead zone={status} label={STATUS_LABEL[status]} count={`${cards.length}건 · ${pointsSum(cards)}점`} />
                  <div className="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto">{cards.map(renderCard)}</div>
                  {status === 'todo' && isOpen && (
                    <Input
                      aria-label="이 스프린트에 추가"
                      placeholder="이 스프린트에 넣을 할 일을 입력하고 Enter"
                      value={adding.todo ?? ''}
                      onChange={(event) => setAdding((current) => ({ ...current, todo: event.target.value }))}
                      onKeyDown={(event) => event.key === 'Enter' && !event.nativeEvent.isComposing && handleAdd('todo')}
                      onBlur={() => handleAdd('todo')}
                    />
                  )}
                </Column>
              )
            })}

            <aside aria-label="스프린트 현황" className="flex min-h-0 flex-col gap-5 overflow-y-auto rounded-lg border bg-card p-4">
              <section>
                <h3 className="mb-2 text-[13px] text-muted-foreground">스프린트 목표</h3>
                <p className="break-words whitespace-pre-wrap">{sprint.goal.trim() || '목표를 적어 두지 않았습니다.'}</p>
              </section>
              <section>
                <h3 className="mb-2 flex justify-between text-[13px] text-muted-foreground">
                  진행률 <span className="text-foreground">{progress.percent}%</span>
                </h3>
                <ProgressBar progress={progress} />
                <p className="mt-2 text-xs text-muted-foreground">
                  완료 {progress.burned}점 / 전체 {progress.total}점 · 남은 일 {progress.left}건
                </p>
              </section>
              <section>
                <h3 className="mb-2 text-[13px] text-muted-foreground">번다운</h3>
                <Burndown sprint={sprint} tasks={sprintTasks} />
                <p className="mt-2 flex items-center gap-1.5 text-xs text-muted-foreground">
                  <span className="burndown-key ideal" /> 계획 <span className="burndown-key actual ml-2" /> 실제 남은 포인트
                </p>
              </section>
            </aside>
          </div>
          <DragOverlay>{dragging && <CardFace task={dragging} isOverdue={false} />}</DragOverlay>
        </DndContext>
      )}

      {sprintDialog && (
        <SprintDialog
          sprint={sprintDialog === 'edit' ? sprint : null}
          onSave={(patch) => {
            if (sprintDialog === 'edit' && sprint) void work.patchSprint(sprint.id, patch)
            else void work.addSprint(patch).then((created) => created && setSprintId(created.id))
          }}
          onDelete={sprintDialog === 'edit' && sprint ? () => setConfirming('delete') : undefined}
          onClose={() => setSprintDialog(null)}
        />
      )}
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
        open={confirming === 'finish' && sprint !== null}
        title={`"${sprint?.name ?? ''}"을(를) 종료할까요?`}
        description={progress.left > 0 ? `끝내지 못한 할 일 ${progress.left}건은 백로그로 돌아갑니다.` : undefined}
        confirmLabel="종료"
        onConfirm={() => {
          setConfirming(null)
          void handleFinish()
        }}
        onCancel={() => setConfirming(null)}
      />
      <ConfirmDialog
        open={confirming === 'delete' && sprint !== null}
        title={`"${sprint?.name ?? ''}"을(를) 삭제할까요?`}
        description="들어 있던 할 일은 지워지지 않고 백로그로 돌아갑니다."
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => {
          setConfirming(null)
          if (sprint) {
            setSprintId(null)
            void work.removeSprint(sprint.id)
          }
        }}
        onCancel={() => setConfirming(null)}
      />
    </div>
  )
}

function Column({
  zone,
  label,
  isDisabled = false,
  children
}: {
  zone: Zone
  label: string
  isDisabled?: boolean
  children: ReactNode
}) {
  const { setNodeRef, isOver } = useDroppable({ id: zone, disabled: isDisabled })
  return (
    <section
      ref={setNodeRef}
      data-column={zone}
      aria-label={label}
      className={cn('flex min-h-0 flex-col gap-3 rounded-lg border bg-surface-2 p-3', isOver && 'border-ring')}
    >
      {children}
    </section>
  )
}

function ColumnHead({ zone, label, count }: { zone: Zone; label: string; count: string }) {
  return (
    <div className={cn('flex items-center gap-2 px-1 font-semibold', COLUMN_HEAD[zone])}>
      <span>{label}</span>
      <span data-count className="text-xs font-normal text-muted-foreground">{count}</span>
    </div>
  )
}

function Card({
  task,
  isOverdue,
  isDragging,
  onOpen
}: {
  task: Task
  isOverdue: boolean
  isDragging: boolean
  onOpen: () => void
}) {
  const { attributes, listeners, setNodeRef } = useDraggable({ id: task.id })
  return (
    <div
      ref={setNodeRef}
      data-card={task.id}
      className={cn(isDragging && 'opacity-30')}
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
      <CardFace task={task} isOverdue={isOverdue} />
    </div>
  )
}

/** 카드의 겉모습. 끌고 있는 동안 마우스를 따라다니는 것도 이것이다. */
function CardFace({ task, isOverdue }: { task: Task; isOverdue: boolean }) {
  return (
    <div
      className={cn(
        'flex cursor-grab flex-col gap-2 rounded-md border bg-card p-3 hover:border-border-strong',
        priorityEdge(task.priority)
      )}
    >
      <div className={cn('flex items-center gap-2', task.status === 'done' && 'text-muted-foreground line-through')}>
        <PriorityDot priority={task.priority} />
        <span className="min-w-0 break-words">{task.title}</span>
      </div>
      <div className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
        <span
          title="포인트"
          aria-label={`${pointsOf(task)}점`}
          className="inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-foreground px-1.5 text-background tabular-nums"
        >
          {pointsOf(task)}
        </span>
        {(task.startDate || task.dueDate) && (
          <span className={cn(isOverdue && 'text-destructive')}>{rangeLabel(task.startDate, task.dueDate)}</span>
        )}
        {task.assignee && <span className="rounded-sm bg-secondary px-1.5 py-0.5">{task.assignee}</span>}
      </div>
    </div>
  )
}
