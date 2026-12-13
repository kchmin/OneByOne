import { Bell, Flag, ListChecks, StickyNote, Trash2 } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { PriorityDot, PriorityPicker } from '@/components/Priority'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { formatTime, rangeLabel, shortDate, today, ymd } from '@/lib/dates'
import { priorityEdge } from '@/lib/priority'
import { cn } from '@/lib/utils'
import type { Task } from '@/shared/types'
import { TaskDialog } from '@/work/TaskDialog'
import { allTags, todoSections, type TodoFilter } from '@/work/todoSections'
import { useWork } from '@/work/WorkContext'

const FILTERS: [TodoFilter, string][] = [
  ['open', '해야 할 일'],
  ['today', '오늘'],
  ['done', '완료'],
  ['all', '전체']
]

/** 할 일 목록. 묶는 규칙과 문구는 기존 앱과 같다. */
export function TodoPage() {
  const work = useWork()
  const [filter, setFilter] = useState<TodoFilter>('open')
  const [title, setTitle] = useState('')
  /** 새로 추가할 할 일의 중요도 색 */
  const [priority, setPriority] = useState(0)
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [editingId, setEditingId] = useState<number | null>(null)
  const [deleting, setDeleting] = useState<Task | null>(null)
  /** 고른 태그가 있으면 그 태그가 붙은 할 일만 보여 준다. */
  const [tag, setTag] = useState<string | null>(null)

  const tags = allTags(work.tasks)
  const activeTag = tag && tags.includes(tag) ? tag : null
  const now = today()
  const sections = todoSections(work.tasks, filter, now, activeTag)
  const editing = work.tasks.find((t) => t.id === editingId) ?? null
  const openCount = work.tasks.filter((t) => t.status !== 'done').length
  const isEmpty = sections.every((s) => s.tasks.length === 0)

  const handleAdd = () => {
    if (!title.trim()) return
    const [start, end] = from && to && from > to ? [to, from] : [from, to]
    void work.addTask({ title, startDate: start || null, dueDate: end || null, priority })
    setTitle('')
  }

  const toggleTag = (name: string) => setTag(activeTag === name ? null : name)

  return (
    <div className="mx-auto flex max-w-5xl flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center gap-3">
        <h1>할 일</h1>
        <span className="text-muted-foreground">남은 일 {openCount}건</span>
        <div role="tablist" aria-label="보기" className="ml-auto flex gap-1 rounded-md bg-secondary p-1">
          {FILTERS.map(([key, label]) => (
            <button
              key={key}
              role="tab"
              aria-selected={filter === key}
              className={cn(
                'h-7 rounded-sm px-3 text-[13px] text-muted-foreground',
                filter === key && 'bg-background text-foreground shadow-sm'
              )}
              onClick={() => setFilter(key)}
            >
              {label}
            </button>
          ))}
        </div>
      </header>

      <div className="flex flex-wrap items-center gap-2 rounded-lg border bg-card p-3">
        <Input
          className="min-w-52 flex-1"
          aria-label="새 할 일"
          placeholder="할 일을 입력하고 Enter"
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          onKeyDown={(event) => event.key === 'Enter' && !event.nativeEvent.isComposing && handleAdd()}
        />
        <span className="text-xs text-muted-foreground">기간</span>
        <Input
          type="date"
          className="w-40"
          title="기간 시작일"
          aria-label="기간 시작일"
          value={from}
          max={to || undefined}
          onChange={(event) => setFrom(event.target.value)}
        />
        <span className="text-xs text-muted-foreground">~</span>
        <Input
          type="date"
          className="w-40"
          title="기간 종료일 (기한)"
          aria-label="기간 종료일 (기한)"
          value={to}
          min={from || undefined}
          onChange={(event) => setTo(event.target.value)}
        />
        <PriorityPicker isCompact value={priority} onChange={setPriority} />
        <Button disabled={!title.trim()} onClick={handleAdd}>추가</Button>
      </div>

      {tags.length > 0 && (
        <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="태그로 걸러 보기">
          <span className="mr-1 text-xs text-muted-foreground">태그</span>
          <TagButton isActive={activeTag === null} onClick={() => setTag(null)}>전체</TagButton>
          {tags.map((name) => (
            <TagButton key={name} isActive={activeTag === name} onClick={() => toggleTag(name)}>
              #{name}
            </TagButton>
          ))}
        </div>
      )}

      {work.isLoaded && isEmpty && (
        <p className="py-16 text-center text-muted-foreground">
          {filter === 'done' ? '완료한 일이 없습니다.' : '할 일이 없습니다.'}
        </p>
      )}

      {sections.map((section) => (
        <section key={section.name} aria-label={section.name} className="flex flex-col gap-1">
          <h3 className={cn('flex items-center gap-2 py-1', section.name === '기한 지남' && 'text-destructive')}>
            {section.name}
            <span className="text-xs font-normal text-muted-foreground">{section.tasks.length}</span>
          </h3>
          <ul className="overflow-hidden rounded-lg border bg-card">
            {section.tasks.map((t) => {
              const isDone = t.status === 'done'
              const isOverdue = !isDone && !!t.dueDate && t.dueDate < now
              return (
                <li
                  key={t.id}
                  className={cn(
                    'group flex min-h-11 cursor-pointer flex-wrap items-center gap-2 border-b px-3 py-2 last:border-b-0 hover:bg-accent',
                    priorityEdge(t.priority)
                  )}
                  onClick={() => setEditingId(t.id)}
                >
                  <Checkbox
                    checked={isDone}
                    title={isDone ? '완료 취소' : '완료'}
                    aria-label={`"${t.title}" ${isDone ? '완료 취소' : '완료'}`}
                    onClick={(event) => event.stopPropagation()}
                    onCheckedChange={(value) => void work.patchTask(t.id, { status: value === true ? 'done' : 'todo' })}
                  />
                  <button
                    type="button"
                    className={cn(
                      'flex min-w-40 flex-1 items-center gap-2 text-left',
                      isDone && 'text-muted-foreground line-through'
                    )}
                  >
                    <PriorityDot priority={t.priority} />
                    {t.title}
                  </button>
                  {t.status === 'doing' && <Chip className="text-primary">진행 중</Chip>}
                  {t.checklist.length > 0 && (
                    <Chip title="하위 할 일">
                      <ListChecks className="size-3" />
                      {t.checklist.filter((item) => item.done).length}/{t.checklist.length}
                    </Chip>
                  )}
                  {t.tags.map((name) => (
                    <TagButton
                      key={name}
                      title="이 태그만 보기"
                      isActive={activeTag === name}
                      onClick={(event) => {
                        event.stopPropagation()
                        toggleTag(name)
                      }}
                    >
                      #{name}
                    </TagButton>
                  ))}
                  {t.remindAt && !isDone && (
                    <Chip title="알림 시각">
                      <Bell className="size-3" />
                      {shortDate(ymd(new Date(t.remindAt)))} {formatTime(t.remindAt)}
                    </Chip>
                  )}
                  {t.assignee && <Chip>{t.assignee}</Chip>}
                  {t.sprintId && (
                    <Chip title="스프린트">
                      <Flag className="size-3" />
                      {work.sprints.find((s) => s.id === t.sprintId)?.name ?? '스프린트'}
                    </Chip>
                  )}
                  {t.memoId && (
                    <Chip title="메모지와 연결된 할 일">
                      <StickyNote className="size-3" />
                      메모
                    </Chip>
                  )}
                  {t.meetingId && (
                    <Link
                      to={`/meetings/${t.meetingId}`}
                      title="회의 보기"
                      className="rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-primary underline-offset-4 hover:underline"
                      onClick={(event) => event.stopPropagation()}
                    >
                      회의: {t.meetingTitle}
                    </Link>
                  )}
                  {(t.startDate || t.dueDate) && (
                    <span className={cn('text-xs text-muted-foreground', isOverdue && 'text-destructive')}>
                      {rangeLabel(t.startDate, t.dueDate)}
                      {t.startTime && ` ${t.startTime}${t.endTime ? `~${t.endTime}` : ''}`}
                    </span>
                  )}
                  <Button
                    variant="ghost"
                    size="icon-sm"
                    title="삭제"
                    aria-label={`"${t.title}" 삭제`}
                    className="text-muted-foreground opacity-0 group-hover:opacity-100 focus-visible:opacity-100"
                    onClick={(event) => {
                      // 행을 누른 것으로 처리되어 편집 창이 열리지 않게 한다.
                      event.stopPropagation()
                      setDeleting(t)
                    }}
                  >
                    <Trash2 />
                  </Button>
                </li>
              )
            })}
          </ul>
        </section>
      ))}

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

function Chip({ title, className, children }: { title?: string; className?: string; children: ReactNode }) {
  return (
    <span
      title={title}
      className={cn('flex items-center gap-1 rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground', className)}
    >
      {children}
    </span>
  )
}

function TagButton({
  isActive,
  title,
  onClick,
  children
}: {
  isActive: boolean
  title?: string
  onClick: (event: React.MouseEvent) => void
  children: ReactNode
}) {
  return (
    <button
      type="button"
      title={title}
      aria-pressed={isActive}
      className={cn(
        'rounded-sm px-1.5 py-0.5 text-xs',
        isActive ? 'bg-primary text-primary-foreground' : 'bg-secondary text-muted-foreground hover:text-foreground'
      )}
      onClick={onClick}
    >
      {children}
    </button>
  )
}
