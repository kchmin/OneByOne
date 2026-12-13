import { useState, type ReactNode } from 'react'
import { RichText } from '@/components/RichText'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { toLocalInput, ymd } from '@/lib/dates'
import { cn } from '@/lib/utils'
import type { CalendarEvent, EventPatch } from '@/shared/types'

type Props = {
  /** 없으면 새 일정 */
  event: CalendarEvent | null
  /** 새 일정의 날짜 (YYYY-MM-DD) */
  day?: string
  /** 새 일정의 시작 시각 (HH:MM). 없으면 오전 9시 */
  time?: string
  onSave: (patch: EventPatch) => void
  onDelete?: () => void
  onClose: () => void
}

/** 시작 시각의 한 시간 뒤 (자정을 넘기지 않게) */
function hourAfter(time: string): string {
  const hour = Number(time.slice(0, 2))
  return hour >= 23 ? '23:59' : `${String(hour + 1).padStart(2, '0')}:${time.slice(3)}`
}

/** 일정을 만들거나 고치는 창. 항목과 규칙은 기존 앱과 같다. */
export function EventDialog({ event, day, time, onSave, onDelete, onClose }: Props) {
  const startAt = time ?? '09:00'
  const initialStart = event ? toLocalInput(event.startsAt) : `${day}T${startAt}`
  const initialEnd = event?.endsAt ? toLocalInput(event.endsAt) : event ? '' : `${day}T${hourAfter(startAt)}`
  const [title, setTitle] = useState(event?.title ?? '')
  const [isAllDay, setIsAllDay] = useState(event?.allDay ?? false)
  const [date, setDate] = useState(initialStart.slice(0, 10))
  const [endDate, setEndDate] = useState(initialEnd.slice(0, 10) || initialStart.slice(0, 10))
  const [startTime, setStartTime] = useState(initialStart.slice(11))
  const [endTime, setEndTime] = useState(initialEnd.slice(11))
  const [location, setLocation] = useState(event?.location ?? '')
  const [notes, setNotes] = useState(event?.notes ?? '')

  /** 시작일을 바꾸면 기간 길이를 유지한 채 종료일도 함께 옮긴다. */
  const handleStartChange = (value: string) => {
    if (value && date && endDate) {
      const shift = new Date(`${value}T00:00`).getTime() - new Date(`${date}T00:00`).getTime()
      setEndDate(ymd(new Date(new Date(`${endDate}T00:00`).getTime() + shift)))
    }
    setDate(value)
  }

  const handleSave = () => {
    if (!title.trim() || !date) return
    const lastDay = endDate && endDate > date ? endDate : date
    const startsAt = new Date(`${date}T${isAllDay ? '00:00' : startTime || '09:00'}`)
    let endsAt: Date | null
    if (isAllDay) endsAt = lastDay > date ? new Date(`${lastDay}T23:59`) : null
    else endsAt = endTime || lastDay > date ? new Date(`${lastDay}T${endTime || '23:59'}`) : null
    if (endsAt && endsAt <= startsAt) endsAt = null
    onSave({
      title,
      allDay: isAllDay,
      startsAt: startsAt.toISOString(),
      endsAt: endsAt ? endsAt.toISOString() : null,
      location,
      notes
    })
    onClose()
  }

  return (
    <Dialog open onOpenChange={(next) => !next && onClose()}>
      <DialogContent className="flex max-h-[90vh] flex-col gap-0 p-0 sm:max-w-2xl">
        <DialogHeader className="border-b p-6 pb-4">
          <DialogTitle>{event ? '일정' : '새 일정'}</DialogTitle>
          <DialogDescription className="sr-only">일정의 내용을 적고 저장합니다.</DialogDescription>
        </DialogHeader>

        <div className="grid min-h-0 gap-x-4 gap-y-5 overflow-y-auto p-6 sm:grid-cols-2">
          <Field label="제목" htmlFor="event-title" isWide>
            <Input
              id="event-title"
              autoFocus
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && !e.nativeEvent.isComposing && handleSave()}
            />
          </Field>
          <Field label="기간 시작" htmlFor="event-start-date">
            <div className="flex gap-2">
              <Input id="event-start-date" type="date" value={date} onChange={(e) => handleStartChange(e.target.value)} />
              {!isAllDay && (
                <Input
                  type="time"
                  className="w-36 shrink-0"
                  aria-label="시작 시각"
                  value={startTime}
                  onChange={(e) => setStartTime(e.target.value)}
                />
              )}
            </div>
          </Field>
          <Field label="기간 종료" htmlFor="event-end-date">
            <div className="flex gap-2">
              <Input
                id="event-end-date"
                type="date"
                value={endDate}
                min={date || undefined}
                onChange={(e) => setEndDate(e.target.value)}
              />
              {!isAllDay && (
                <Input
                  type="time"
                  className="w-36 shrink-0"
                  aria-label="끝 시각"
                  value={endTime}
                  onChange={(e) => setEndTime(e.target.value)}
                />
              )}
            </div>
          </Field>
          <div className="flex items-center gap-2 sm:col-span-2">
            <Checkbox id="event-all-day" checked={isAllDay} onCheckedChange={(value) => setIsAllDay(value === true)} />
            <Label htmlFor="event-all-day" className="font-normal">하루 종일</Label>
          </div>
          <Field label="장소" htmlFor="event-location" isWide>
            <Input id="event-location" value={location} onChange={(e) => setLocation(e.target.value)} />
          </Field>
          <div role="group" aria-label="메모" className="flex flex-col gap-1.5 sm:col-span-2">
            <span className="text-sm font-medium text-muted-foreground">메모</span>
            <RichText label="메모" value={notes} onChange={setNotes} placeholder="자세한 내용을 적어 두세요" />
          </div>
        </div>

        <DialogFooter className="mx-0 mb-0 items-center p-4">
          {event && onDelete && (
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
          <Button disabled={!title.trim() || !date} onClick={handleSave}>저장</Button>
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
