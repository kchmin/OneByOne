import { ChevronLeft, ChevronRight, Search, Square, SquareCheck } from 'lucide-react'
import { useMemo, useState, type ReactNode } from 'react'
import { useNavigate } from 'react-router'
import { useLayout } from '@/app/layoutContext'
import { PriorityDot, PriorityPicker } from '@/components/Priority'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { addDays, dayDiff, rangeLabel, shortDate, today, ymd } from '@/lib/dates'
import { cn } from '@/lib/utils'
import type { Task } from '@/shared/types'
import { useMeetings } from '@/meeting/useMeetings'
import { DAILY_FIELDS, latestLog } from '@/work/daily'
import { EventDialog } from '@/work/EventDialog'
import { agendaOf, dayName, homeTasks, weekOf, WEEK_ROWS, type HomeKind } from '@/work/home'
import { sprintProgress, sprintTasksOf } from '@/work/scrum'
import { ProgressBar } from '@/work/SprintSummary'
import { TaskDialog } from '@/work/TaskDialog'
import { useScrumLogs } from '@/work/useScrumLogs'
import { useWork } from '@/work/WorkContext'

const WEEKDAYS = '일월화수목금토'
const KIND_LABEL: Record<HomeKind, string> = { event: '일정', meeting: '회의', task: '할 일' }

/** "최근 회의" 칸에 보여 주는 수 */
const RECENT_MEETINGS = 5

/** 처음 보이는 화면. 오늘 챙길 것을 한곳에 모은다. 구성은 기존 앱의 홈과 같다. */
export function HomePage() {
  const work = useWork()
  const navigate = useNavigate()
  const { openSearch } = useLayout()
  const [title, setTitle] = useState('')
  /** 새로 추가할 할 일의 중요도 색 */
  const [priority, setPriority] = useState(0)
  /** 제목의 ‹ › 로 앞뒤로 넘긴 날짜 수. 0이면 오늘을 본다. */
  const [shift, setShift] = useState(0)
  const [openTaskId, setOpenTaskId] = useState<number | null>(null)
  const [openEventId, setOpenEventId] = useState<number | null>(null)
  const now = today()
  /** 지금 보고 있는 날짜: 제목에 적힌 날짜이자 일주일 달력의 가운데 날짜 */
  const focus = addDays(now, shift)
  const date = new Date(`${focus}T00:00`)

  const groups = useMemo(() => homeTasks(work.tasks, now), [work.tasks, now])
  // 스크럼 칸에는 진행 중인 스프린트만 보인다.
  const sprint = work.sprints.find((s) => s.status === 'active') ?? null
  const progress = sprintProgress(sprint ? sprintTasksOf(work.tasks, sprint.id) : [])
  const sprintDaysLeft = sprint ? dayDiff(now, sprint.endDate) : 0
  const [scrumLogs] = useScrumLogs()
  // 데일리 스크럼은 오늘 기록, 없으면 가장 최근 기록을 보여 준다.
  const daily = latestLog(scrumLogs, now)
  const { meetings } = useMeetings()
  const agenda = useMemo(() => agendaOf(work.events, meetings, work.tasks, focus), [work.events, meetings, work.tasks, focus])
  const week = useMemo(() => weekOf(work.events, meetings, work.tasks, now, shift), [work.events, meetings, work.tasks, now, shift])
  const openTask = work.tasks.find((task) => task.id === openTaskId) ?? null
  const openEvent = work.events.find((event) => event.id === openEventId) ?? null

  const handleOpen = (kind: HomeKind, id: number) => {
    if (kind === 'event') setOpenEventId(id)
    else if (kind === 'task') setOpenTaskId(id)
    else void navigate(`/meetings/${id}`)
  }

  const handleAdd = () => {
    if (!title.trim()) return
    void work.addTask({ title, dueDate: now, priority })
    setTitle('')
  }

  const stats: { label: string; value: number; tone?: string; path: string }[] = [
    // 숫자는 일정과 회의만 센다 (할 일은 옆의 "오늘까지 할 일"에서 센다).
    { label: '오늘 일정', value: agenda.filter((item) => item.kind !== 'task').length, path: '/calendar' },
    { label: '오늘까지 할 일', value: groups.dueToday.length, path: '/todo' },
    { label: '기한 지남', value: groups.late.length, tone: groups.late.length ? 'text-destructive' : undefined, path: '/todo' },
    { label: '진행 중', value: groups.doing.length, path: '/kanban' },
    { label: '이번 주 완료', value: groups.doneThisWeek.length, tone: 'text-success', path: '/report' }
  ]

  const renderTask = (task: Task, tag?: string) => (
    <li
      key={task.id}
      className="flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 hover:bg-accent"
      onClick={() => setOpenTaskId(task.id)}
    >
      <Checkbox
        checked={false}
        title="완료"
        aria-label={`"${task.title}" 완료`}
        onClick={(event) => event.stopPropagation()}
        onCheckedChange={() => void work.patchTask(task.id, { status: 'done' })}
      />
      <button type="button" className="flex min-w-0 flex-1 items-center gap-2 text-left">
        <PriorityDot priority={task.priority} />
        <span className="truncate">{task.title}</span>
      </button>
      {tag && (
        <span
          className={cn(
            'shrink-0 rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground',
            tag.endsWith('지남') && 'text-destructive'
          )}
        >
          {tag}
        </span>
      )}
      {(task.startDate || task.dueDate) && (
        <span className={cn('shrink-0 text-xs text-muted-foreground', task.dueDate && task.dueDate < now && 'text-destructive')}>
          {rangeLabel(task.startDate, task.dueDate)}
        </span>
      )}
    </li>
  )

  return (
    <div className="mx-auto flex max-w-6xl flex-col gap-4 p-6">
      <header className="grid grid-cols-[1fr_auto_1fr] items-center gap-2">
        <div>
          {shift !== 0 && (
            <Button variant="secondary" size="sm" title="오늘이 가운데 오게 돌아갑니다" onClick={() => setShift(0)}>
              오늘로
            </Button>
          )}
        </div>
        {/* 날짜와 요일은 가운데에, 좌우의 단추로 아래 일주일 달력을 하루씩 넘긴다. */}
        <div className="flex items-center gap-2">
          <Button variant="ghost" size="icon-sm" title="하루 전으로" aria-label="하루 전으로" onClick={() => setShift((s) => s - 1)}>
            <ChevronLeft />
          </Button>
          <h1>
            {date.getMonth() + 1}월 {date.getDate()}일 {WEEKDAYS[date.getDay()]}요일
          </h1>
          <Button variant="ghost" size="icon-sm" title="하루 뒤로" aria-label="하루 뒤로" onClick={() => setShift((s) => s + 1)}>
            <ChevronRight />
          </Button>
        </div>
        <div className="flex justify-end gap-2">
          <Button variant="secondary" title="회의·할 일·일정·메모를 한 번에 찾기 (Ctrl+K)" onClick={openSearch}>
            <Search />
            전체 검색
            <kbd className="font-mono text-xs text-muted-foreground">Ctrl+K</kbd>
          </Button>
          <Button variant="secondary" onClick={() => void navigate('/report')}>
            업무 보고서
          </Button>
        </div>
      </header>

      <section aria-label="가운데 날짜 앞뒤 일주일" className="grid grid-cols-7 gap-2">
        {week.map(({ day, date: weekDate, items, diff }) => (
          <div
            key={day}
            data-day={day}
            className={cn(
              'flex min-h-36 min-w-0 flex-col gap-1 rounded-lg border bg-card p-2',
              diff === 0 && 'border-primary',
              diff < 0 && 'bg-surface-2',
              diff === shift && shift !== 0 && 'border-border-strong'
            )}
          >
            <button
              type="button"
              title="달력에서 보기"
              className={cn(
                'flex items-baseline gap-1.5 text-xs text-muted-foreground',
                weekDate.getDay() === 0 && 'text-destructive',
                weekDate.getDay() === 6 && 'text-primary'
              )}
              onClick={() => void navigate('/calendar')}
            >
              <span>{dayName(diff, weekDate)}</span>
              <b className={cn('text-sm font-semibold', weekDate.getDay() % 6 !== 0 && 'text-foreground')}>
                {weekDate.getMonth() + 1}.{weekDate.getDate()}
              </b>
              {Math.abs(diff) <= 1 && <span>{WEEKDAYS[weekDate.getDay()]}</span>}
            </button>
            <div className="flex flex-col gap-0.5">
              {items.slice(0, WEEK_ROWS).map((item) => {
                const Check = item.isDone ? SquareCheck : Square
                return (
                  <button
                    key={item.key}
                    type="button"
                    title={item.title}
                    className={cn('cal-item', `cal-${item.kind}`, item.isDone && 'done', item.isOverdue && 'overdue')}
                    onClick={() => handleOpen(item.kind, item.id)}
                  >
                    {item.kind === 'task' && <Check className="cal-check" aria-label={item.isDone ? '완료' : '할 일'} />}
                    {item.time && <span className="cal-time">{item.time}</span>}
                    {item.title}
                  </button>
                )
              })}
              {items.length > WEEK_ROWS && (
                <button type="button" className="cal-more" onClick={() => void navigate('/calendar')}>
                  +{items.length - WEEK_ROWS}개 더
                </button>
              )}
              {items.length === 0 && <span className="px-1 text-xs text-subtle-foreground">일정 없음</span>}
            </div>
          </div>
        ))}
      </section>

      <div className="grid grid-cols-5 gap-2">
        {stats.map((stat) => (
          <button
            key={stat.label}
            type="button"
            className="flex flex-col items-start gap-1 rounded-lg border bg-card px-4 py-3 text-left hover:bg-accent"
            onClick={() => void navigate(stat.path)}
          >
            <b className={cn('text-[22px] leading-none font-semibold tabular-nums', stat.tone)}>{stat.value}</b>
            <span className="text-xs text-muted-foreground">{stat.label}</span>
          </button>
        ))}
      </div>

      <div className="flex flex-wrap items-center gap-2 rounded-lg border bg-card p-3">
        <Input
          className="min-w-52 flex-1"
          aria-label="오늘 할 일"
          placeholder="오늘 할 일을 입력하고 Enter"
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          onKeyDown={(event) => event.key === 'Enter' && !event.nativeEvent.isComposing && handleAdd()}
        />
        <PriorityPicker isCompact value={priority} onChange={setPriority} />
        <Button disabled={!title.trim()} onClick={handleAdd}>추가</Button>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card
          title={shift === 0 ? '오늘 일정' : `${date.getMonth() + 1}월 ${date.getDate()}일 (${WEEKDAYS[date.getDay()]}) 일정`}
          linkLabel="달력 보기"
          onLink={() => void navigate('/calendar')}
          empty={agenda.length === 0 && `${shift === 0 ? '오늘' : '이 날짜에'} 잡힌 일정, 회의, 할 일이 없습니다.`}
        >
          {agenda.map((item) => (
            <li
              key={item.key}
              data-kind={item.kind}
              className="flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 hover:bg-accent"
              onClick={() => handleOpen(item.kind, item.id)}
            >
              <span className="w-28 shrink-0 text-xs text-muted-foreground tabular-nums">{item.time}</span>
              <button
                type="button"
                className={cn('min-w-0 flex-1 truncate text-left', item.isDone && 'text-muted-foreground line-through')}
              >
                {item.title}
              </button>
              {item.sub && <span className="shrink-0 text-xs text-muted-foreground">{item.sub}</span>}
              <span className={cn('cal-legend shrink-0', `cal-${item.kind}`, item.isDone && 'done')}>
                {item.isDone ? '완료' : KIND_LABEL[item.kind]}
              </span>
            </li>
          ))}
        </Card>

        <Card
          title="챙겨야 할 일"
          linkLabel="할 일 보기"
          onLink={() => void navigate('/todo')}
          empty={groups.dueToday.length + groups.soon.length === 0 && '오늘이나 사흘 안에 기한이 오는 일이 없습니다.'}
        >
          {groups.dueToday.map((task) => renderTask(task, '오늘'))}
          {groups.soon.map((task) => renderTask(task))}
        </Card>

        <Card
          title="밀린 일정"
          linkLabel="할 일 보기"
          onLink={() => void navigate('/todo')}
          empty={groups.late.length === 0 && '기한이 지난 일이 없습니다.'}
        >
          {groups.late.map((task) => renderTask(task, `${dayDiff(task.dueDate ?? now, now)}일 지남`))}
        </Card>

        <Card
          title="기간 없는 할 일"
          linkLabel="할 일 보기"
          onLink={() => void navigate('/todo')}
          empty={groups.noDate.length === 0 && '기간을 정하지 않은 할 일이 없습니다.'}
        >
          {groups.noDate.map((task) => renderTask(task))}
        </Card>

        <Card
          title="최근 회의"
          linkLabel="회의 보기"
          onLink={() => void navigate('/meetings')}
          empty={meetings.length === 0 && '등록된 회의가 없습니다.'}
        >
          {meetings.slice(0, RECENT_MEETINGS).map((meeting) => (
            <li
              key={meeting.id}
              className="flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 hover:bg-accent"
              onClick={() => void navigate(`/meetings/${meeting.id}`)}
            >
              <span className="w-20 shrink-0 text-xs text-muted-foreground tabular-nums">
                {shortDate(ymd(new Date(meeting.startedAt)))}
              </span>
              <button type="button" className="min-w-0 flex-1 truncate text-left">
                {meeting.title}
              </button>
              {meeting.place && <span className="shrink-0 text-xs text-muted-foreground">{meeting.place}</span>}
              {meeting.attendeeCount > 0 && (
                <span className="shrink-0 rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground">
                  참석 {meeting.attendeeCount}명
                </span>
              )}
            </li>
          ))}
        </Card>

        <section aria-label="스크럼" className="flex flex-col gap-2 rounded-xl border bg-card p-4">
          <div className="flex items-center justify-between">
            <h3>스크럼</h3>
            <Button variant="link" size="xs" className="px-0" onClick={() => void navigate('/scrum')}>
              스크럼 보기
            </Button>
          </div>
          {!sprint ? (
            <p className="px-2 py-1.5 text-muted-foreground">진행 중인 스프린트가 없습니다.</p>
          ) : (
            <div className="flex flex-col gap-2 px-2 py-1.5">
              <div className="flex flex-wrap items-baseline gap-x-2">
                <b className="font-semibold">{sprint.name}</b>
                <span className="text-xs text-muted-foreground">
                  {rangeLabel(sprint.startDate, sprint.endDate)} ·{' '}
                  {sprintDaysLeft >= 0 ? `종료까지 ${sprintDaysLeft}일` : `종료일 ${-sprintDaysLeft}일 지남`}
                </span>
              </div>
              <ProgressBar progress={progress} />
              <p className="text-xs text-muted-foreground">
                완료 {progress.burned}점 / 전체 {progress.total}점 ({progress.percent}%) · 남은 일 {progress.left}건
              </p>
              {sprint.goal.trim() && <p className="break-words whitespace-pre-wrap">{sprint.goal}</p>}
            </div>
          )}
          <div data-daily className="mt-1 flex flex-col gap-2 border-t px-2 pt-3">
            <h4 className="flex items-baseline gap-2 font-semibold">
              데일리 스크럼
              <span className="text-xs font-normal text-muted-foreground">
                {daily ? (daily.date === now ? '오늘' : `${shortDate(daily.date)} (오늘 기록 없음)`) : ''}
              </span>
            </h4>
            {!daily && <p className="text-muted-foreground">저장한 데일리 스크럼이 없습니다.</p>}
            {daily &&
              DAILY_FIELDS.filter(([key]) => daily[key].trim()).map(([key, label]) => (
                <div key={key} className="flex flex-col gap-0.5">
                  <span className="text-xs text-muted-foreground">{label}</span>
                  <p className="break-words whitespace-pre-wrap">{daily[key].trim()}</p>
                </div>
              ))}
          </div>
        </section>
      </div>

      {openTask && (
        <TaskDialog
          key={openTask.id}
          task={openTask}
          sprints={work.sprints}
          onSave={(patch) => void work.patchTask(openTask.id, patch)}
          onDelete={() => void work.removeTask(openTask.id)}
          onClose={() => setOpenTaskId(null)}
        />
      )}
      {openEvent && (
        <EventDialog
          key={openEvent.id}
          event={openEvent}
          onSave={(patch) => void work.patchEvent(openEvent.id, patch)}
          onDelete={() => void work.removeEvent(openEvent.id)}
          onClose={() => setOpenEventId(null)}
        />
      )}
    </div>
  )
}

type CardProps = {
  title: string
  linkLabel: string
  onLink: () => void
  /** 비어 있을 때 보여 줄 문구. 비어 있지 않으면 false */
  empty: string | false
  children: ReactNode
}

/** 홈 화면의 칸 하나 */
function Card({ title, linkLabel, onLink, empty, children }: CardProps) {
  return (
    <section aria-label={title} className="flex flex-col gap-2 rounded-xl border bg-card p-4">
      <div className="flex items-center justify-between">
        <h3>{title}</h3>
        <Button variant="link" size="xs" className="px-0" onClick={onLink}>
          {linkLabel}
        </Button>
      </div>
      {empty ? <p className="px-2 py-1.5 text-muted-foreground">{empty}</p> : <ul className="flex flex-col">{children}</ul>}
    </section>
  )
}
