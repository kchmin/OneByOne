import { ChevronLeft, ChevronRight, Plus, Square, SquareCheck } from 'lucide-react'
import { useMemo, useState, type CSSProperties } from 'react'
import { useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { dayDiff, formatTime, today, ymd } from '@/lib/dates'
import { cn } from '@/lib/utils'
import type { CalendarEvent, MeetingSummary, Task } from '@/shared/types'
import { itemsByDay, layoutCells, MAX_ITEMS, monthDays, shiftDays, shiftTask, type CalItem } from '@/work/calendar'
import { EventDialog } from '@/work/EventDialog'
import { TaskDialog } from '@/work/TaskDialog'
import { useWork } from '@/work/WorkContext'

type Kind = 'event' | 'meeting' | 'task'

const KINDS: [Kind, string][] = [
  ['event', '일정'],
  ['meeting', '회의'],
  ['task', '할 일']
]

const SHOW_KEY = 'onebyone.calendar.show'
const WEEKDAYS = '일월화수목금토'.split('')

/** 요일 색: 일요일과 토요일 */
const weekendClass = (weekday: number) => (weekday === 0 ? 'text-destructive' : weekday === 6 ? 'text-primary' : undefined)

function loadShow(): Record<Kind, boolean> {
  const all = { event: true, meeting: true, task: true }
  try {
    return { ...all, ...(JSON.parse(localStorage.getItem(SHOW_KEY) ?? '{}') as Partial<Record<Kind, boolean>>) }
  } catch {
    return all
  }
}

/** 회의는 #21에서 불러온다. 그때까지는 달력에 회의가 나오지 않는다. */
const NO_MEETINGS: MeetingSummary[] = []
const NO_EVENTS: CalendarEvent[] = []
const NO_TASKS: Task[] = []

/** 달력. 일정, 회의, 할 일을 함께 보여 준다. 배치 규칙은 기존 앱과 같다. */
export function CalendarPage() {
  const work = useWork()
  const navigate = useNavigate()
  const [month, setMonth] = useState(() => {
    const d = new Date()
    return new Date(d.getFullYear(), d.getMonth(), 1)
  })
  /** 종류별로 보일지: 오른쪽 위의 일정·회의·할 일을 누르면 바뀐다. */
  const [show, setShow] = useState(loadShow)
  const [creating, setCreating] = useState<{ kind: 'event' | 'task'; day: string } | null>(null)
  const [editEventId, setEditEventId] = useState<number | null>(null)
  const [editTaskId, setEditTaskId] = useState<number | null>(null)
  const [expanded, setExpanded] = useState<string | null>(null)
  const [dropDay, setDropDay] = useState<string | null>(null)
  const now = today()

  const events = show.event ? work.events : NO_EVENTS
  const tasks = show.task ? work.tasks : NO_TASKS
  const meetings = NO_MEETINGS
  const days = useMemo(() => monthDays(month), [month])
  const cells = useMemo(
    () => layoutCells(days.map(ymd), itemsByDay(events, meetings, tasks)),
    [days, events, meetings, tasks]
  )
  const editEvent = work.events.find((e) => e.id === editEventId) ?? null
  const editTask = work.tasks.find((t) => t.id === editTaskId) ?? null

  const handleToggle = (kind: Kind) =>
    setShow((current) => {
      const next = { ...current, [kind]: !current[kind] }
      localStorage.setItem(SHOW_KEY, JSON.stringify(next))
      return next
    })

  const handleMove = (delta: number) => setMonth((m) => new Date(m.getFullYear(), m.getMonth() + delta, 1))
  const handleToday = () => {
    const d = new Date()
    setMonth(new Date(d.getFullYear(), d.getMonth(), 1))
  }

  /**
   * 끌어온 일정이나 할 일을 다른 날짜로 옮긴다.
   * 잡은 날짜에서 놓은 날짜까지의 일수만큼 기간 전체(시작일과 종료일)를 함께 옮긴다.
   */
  const handleDrop = (day: string, data: string) => {
    setDropDay(null)
    const [key, sourceDay] = data.split('@')
    if (!key || !sourceDay) return
    const delta = dayDiff(sourceDay, day)
    if (!delta) return
    const id = Number(key.slice(1))
    if (key[0] === 't') {
      const task = work.tasks.find((t) => t.id === id)
      if (task) void work.patchTask(id, shiftTask(task, delta))
    } else if (key[0] === 'e') {
      const event = work.events.find((e) => e.id === id)
      if (event) {
        void work.patchEvent(id, {
          startsAt: shiftDays(event.startsAt, delta),
          endsAt: event.endsAt ? shiftDays(event.endsAt, delta) : null
        })
      }
    }
  }

  const renderItem = (item: CalItem, day: string) => (
    <CalendarItem
      key={item.key}
      item={item}
      day={day}
      now={now}
      onOpenEvent={(event) => setEditEventId(event.id)}
      onOpenTask={(task) => setEditTaskId(task.id)}
      onOpenMeeting={(id) => void navigate(`/meetings/${id}`)}
    />
  )

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center gap-2">
        <h1 className="mr-2">{`${month.getFullYear()}년 ${month.getMonth() + 1}월`}</h1>
        <Button variant="secondary" size="icon-sm" title="이전 달" aria-label="이전 달" onClick={() => handleMove(-1)}>
          <ChevronLeft />
        </Button>
        <Button variant="secondary" size="sm" onClick={handleToday}>오늘</Button>
        <Button variant="secondary" size="icon-sm" title="다음 달" aria-label="다음 달" onClick={() => handleMove(1)}>
          <ChevronRight />
        </Button>
        <div className="ml-auto flex flex-wrap items-center gap-2">
          {KINDS.map(([kind, label]) => (
            <button
              key={kind}
              type="button"
              className={cn('cal-legend', `cal-${kind}`, !show[kind] && 'opacity-40 line-through')}
              title={show[kind] ? `누르면 ${label}을(를) 숨깁니다` : `누르면 ${label}을(를) 다시 보여 줍니다`}
              aria-pressed={show[kind]}
              onClick={() => handleToggle(kind)}
            >
              {label}
            </button>
          ))}
          <Button onClick={() => setCreating({ kind: 'event', day: now })}>
            <Plus />
            일정
          </Button>
        </div>
      </header>

      <div className="calendar" role="grid" aria-label={`${month.getFullYear()}년 ${month.getMonth() + 1}월 달력`}>
        {WEEKDAYS.map((name, i) => (
          <div key={name} role="columnheader" className={cn('cal-weekday', weekendClass(i))}>
            {name}
          </div>
        ))}
        {days.map((date) => {
          const day = ymd(date)
          const { lanes, singles } = cells.get(day) ?? { lanes: [], singles: [] }
          const isOpen = expanded === day
          // 기간 막대는 끊기면 안 되므로 항상 모두 그리고, 남는 자리만큼 하루짜리 항목을 보여 준다.
          const room = Math.max(1, MAX_ITEMS - lanes.length)
          const shown = isOpen ? singles : singles.slice(0, room)
          const hidden = singles.length - shown.length
          return (
            <div
              key={day}
              role="gridcell"
              data-day={day}
              className={cn(
                'cal-day',
                isOpen && 'open',
                date.getMonth() !== month.getMonth() && 'other',
                day === now && 'today',
                dropDay === day && 'drop'
              )}
              onClick={() => setCreating({ kind: 'event', day })}
              onDragOver={(e) => {
                e.preventDefault()
                if (dropDay !== day) setDropDay(day)
              }}
              onDragLeave={() => dropDay === day && setDropDay(null)}
              onDrop={(e) => {
                e.preventDefault()
                handleDrop(day, e.dataTransfer.getData('text/plain'))
              }}
            >
              <div className="cal-date">
                <span className={weekendClass(date.getDay())}>{date.getDate()}</span>
                <button
                  type="button"
                  className="cal-add"
                  title="이 날짜에 할 일 추가"
                  aria-label={`${date.getMonth() + 1}월 ${date.getDate()}일에 할 일 추가`}
                  onClick={(e) => {
                    e.stopPropagation()
                    setCreating({ kind: 'task', day })
                  }}
                >
                  + 할 일
                </button>
              </div>
              {lanes.map((item, lane) => (item ? renderItem(item, day) : <div key={`gap${lane}`} className="cal-gap" />))}
              {shown.map((item) => renderItem(item, day))}
              {(hidden > 0 || isOpen) && singles.length > room && (
                <button
                  type="button"
                  className="cal-more"
                  onClick={(e) => {
                    e.stopPropagation()
                    setExpanded(isOpen ? null : day)
                  }}
                >
                  {isOpen ? '접기' : `+${hidden}개 더`}
                </button>
              )}
            </div>
          )
        })}
      </div>

      {creating?.kind === 'event' && (
        <EventDialog event={null} day={creating.day} onSave={(patch) => void work.addEvent(patch)} onClose={() => setCreating(null)} />
      )}
      {creating?.kind === 'task' && (
        <TaskDialog
          task={null}
          defaults={{ dueDate: creating.day }}
          sprints={work.sprints}
          onSave={(patch) => void work.addTask(patch)}
          onClose={() => setCreating(null)}
        />
      )}
      {editEvent && (
        <EventDialog
          key={editEvent.id}
          event={editEvent}
          onSave={(patch) => void work.patchEvent(editEvent.id, patch)}
          onDelete={() => void work.removeEvent(editEvent.id)}
          onClose={() => setEditEventId(null)}
        />
      )}
      {editTask && (
        <TaskDialog
          key={editTask.id}
          task={editTask}
          sprints={work.sprints}
          onSave={(patch) => void work.patchTask(editTask.id, patch)}
          onDelete={() => void work.removeTask(editTask.id)}
          onClose={() => setEditTaskId(null)}
        />
      )}
    </div>
  )
}

type ItemProps = {
  item: CalItem
  /** 이 항목이 그려지는 칸의 날짜 */
  day: string
  now: string
  onOpenEvent: (event: CalendarEvent) => void
  onOpenTask: (task: Task) => void
  onOpenMeeting: (id: number) => void
}

/** 달력 칸 안의 항목 하나 */
function CalendarItem({ item, day, now, onOpenEvent, onOpenTask, onOpenMeeting }: ItemProps) {
  // 막대의 글자는 기간 첫날과 각 주의 첫 칸에만 쓰고, 나머지 칸은 막대만 이어 그린다.
  // 글자를 쓰는 칸의 막대는 이어지는 날짜 수만큼 넓혀서, 긴 제목이 하루 칸에서 잘리지 않게 한다.
  const isLabeled = !item.multi || !!item.label
  const span = item.multi && ['span', item.first && 'span-first', item.last && 'span-last', item.label && 'span-label', item.label?.ends && 'label-ends']
  const wide = item.label ? ({ '--days': item.label.days } as CSSProperties) : undefined
  const dragProps = {
    draggable: true,
    onDragStart: (e: React.DragEvent) => e.dataTransfer.setData('text/plain', `${item.key}@${day}`)
  }

  if (item.kind === 'event') {
    return (
      <button
        type="button"
        data-item={item.key}
        className={cn('cal-item cal-event', span)}
        style={wide}
        title={item.event.title}
        {...dragProps}
        onClick={(e) => {
          e.stopPropagation()
          onOpenEvent(item.event)
        }}
      >
        {isLabeled && !item.event.allDay && item.first && <span className="cal-time">{formatTime(item.event.startsAt)}</span>}
        {isLabeled ? item.event.title : '\u00a0'}
      </button>
    )
  }
  if (item.kind === 'meeting') {
    return (
      <button
        type="button"
        data-item={item.key}
        className="cal-item cal-meeting"
        title={`회의: ${item.meeting.title}`}
        onClick={(e) => {
          e.stopPropagation()
          onOpenMeeting(item.meeting.id)
        }}
      >
        <span className="cal-time">{formatTime(item.meeting.startedAt)}</span>
        {item.meeting.title}
      </button>
    )
  }
  const isDone = item.task.status === 'done'
  const Check = isDone ? SquareCheck : Square
  return (
    <button
      type="button"
      data-item={item.key}
      className={cn('cal-item cal-task', span, isDone && 'done', !isDone && item.task.dueDate && item.task.dueDate < now && 'overdue')}
      style={wide}
      title={item.task.title}
      {...dragProps}
      onClick={(e) => {
        e.stopPropagation()
        onOpenTask(item.task)
      }}
    >
      {isLabeled && <Check className="cal-check" aria-label={isDone ? '완료' : '할 일'} />}
      {isLabeled && item.task.startTime && !item.multi && <span className="cal-time">{item.task.startTime}</span>}
      {isLabeled ? item.task.title : '\u00a0'}
    </button>
  )
}
