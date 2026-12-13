import { useCallback, useEffect, useRef, useState } from 'react'
import Markdown from 'react-markdown'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { ApiError } from '@/api/http'
import { subscribe } from '@/api/events'
import { Attachments } from '@/components/Attachments'
import { AttendeeInput } from '@/components/AttendeeInput'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { formatTime, toLocalInput } from '@/lib/dates'
import type { Meeting, MeetingPatch } from '@/shared/types'
import { formatClock, speakerLabel } from './format'

type Props = {
  id: number
  onDeleted: () => void
}

/** 회의 하나: 기본 정보, 녹음, 받아 적은 글, 회의록. 항목과 문구는 기존 앱과 같다. */
export function MeetingDetail({ id, onDeleted }: Props) {
  /** undefined: 읽는 중, null: 없는 회의 */
  const [meeting, setMeeting] = useState<Meeting | null | undefined>(undefined)
  const [people, setPeople] = useState<string[]>([])
  const [isDeleting, setIsDeleting] = useState(false)
  const audio = useRef<HTMLAudioElement>(null)
  /** 이 화면에서 회의를 지우는 중. 지웠다는 알림을 받고 다시 읽지 않게 한다. */
  const isRemoving = useRef(false)

  const reload = useCallback(async () => {
    try {
      setMeeting(await api.getMeeting(id))
    } catch (cause) {
      // 없는 회의(404)는 알림 대신 화면에 적는다.
      setMeeting((current) => current ?? null)
      if (!(cause instanceof ApiError && cause.status === 404)) toast.error(errorMessage(cause))
    }
  }, [id])

  useEffect(() => {
    const timer = setTimeout(() => {
      void reload()
      void api.listPeople().then(setPeople, () => undefined)
    }, 0)
    // 다른 탭에서 이 회의를 고치면 다시 읽는다.
    const unsubscribe = subscribe<{ id: number }>('meetingChanged', (changed) => {
      if (changed.id === id && !isRemoving.current) void reload()
    })
    return () => {
      clearTimeout(timer)
      unsubscribe()
    }
  }, [id, reload])

  if (meeting === undefined) return <p className="p-6 text-muted-foreground">불러오는 중…</p>
  if (meeting === null) return <p className="p-6 text-muted-foreground">회의를 찾을 수 없습니다.</p>

  const handleUpdate = async (patch: MeetingPatch) => {
    try {
      setMeeting(await api.updateMeeting(id, patch))
      if (patch.attendees) void api.listPeople().then(setPeople, () => undefined)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  const handleDelete = async () => {
    setIsDeleting(false)
    isRemoving.current = true
    try {
      await api.deleteMeeting(id)
      onDeleted()
    } catch (cause) {
      isRemoving.current = false
      toast.error(errorMessage(cause))
    }
  }

  /** 받아 적은 글의 시각을 누르면 녹음의 그 부분부터 듣는다. */
  const handleSeek = (ms: number) => {
    if (!audio.current) return
    audio.current.currentTime = ms / 1000
    // 재생이 시작되기 전에 멈추면 play()가 거절된다. 알릴 일이 아니다.
    audio.current.play().catch(() => undefined)
  }

  const canPlay = meeting.hasAudio && meeting.status === 'done'

  return (
    <div className="flex h-full min-w-0 flex-col gap-4 p-6">
      <header className="flex flex-col gap-4">
        <div className="flex items-end gap-3">
          <TextField
            id="meeting-title"
            label="제목"
            className="flex-1"
            value={meeting.title}
            onCommit={(title) => void handleUpdate({ title })}
          />
          <Button variant="ghost" className="text-destructive hover:text-destructive" onClick={() => setIsDeleting(true)}>
            삭제
          </Button>
        </div>
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="meeting-started" className="text-muted-foreground">일시</Label>
            <Input
              id="meeting-started"
              type="datetime-local"
              value={toLocalInput(meeting.startedAt)}
              onChange={(event) => {
                if (event.target.value) void handleUpdate({ startedAt: new Date(event.target.value).toISOString() })
              }}
            />
          </div>
          <div className="flex flex-col gap-1.5">
            <span className="text-sm font-medium text-muted-foreground">종료</span>
            <span className="flex h-9 items-center" data-meeting-ended>{meeting.endedAt ? formatTime(meeting.endedAt) : '-'}</span>
          </div>
          <TextField
            id="meeting-place"
            label="장소"
            placeholder="예: 3층 대회의실"
            value={meeting.place}
            onCommit={(place) => void handleUpdate({ place })}
          />
          <TextField
            id="meeting-location"
            label="위치"
            placeholder="예: 본사, 서울 강남구 …"
            value={meeting.location}
            onCommit={(location) => void handleUpdate({ location })}
          />
        </div>
        <div role="group" aria-label="참석자" className="flex flex-col gap-1.5">
          <span className="text-sm font-medium text-muted-foreground">참석자</span>
          <AttendeeInput
            label="참석자 이름"
            value={meeting.attendees}
            suggestions={people}
            onChange={(attendees) => void handleUpdate({ attendees })}
          />
        </div>
        <div role="group" aria-label="첨부 파일" className="flex flex-col gap-1.5">
          <span className="text-sm font-medium text-muted-foreground">첨부 파일</span>
          <Attachments kind="meeting" ownerId={meeting.id} />
        </div>
      </header>

      <section aria-label="녹음" className="flex min-h-12 flex-wrap items-center gap-3 rounded-lg border bg-card px-4 py-2">
        <span className="font-semibold">녹음본</span>
        {canPlay ? (
          <audio ref={audio} className="h-9 min-w-64 flex-1" controls preload="metadata" src={api.meetingAudioUrl(id)} />
        ) : (
          <span className="text-muted-foreground">
            {meeting.status === 'recording' ? '녹음하고 있습니다.' : '녹음 파일이 없습니다.'}
          </span>
        )}
      </section>

      <div className="grid min-h-72 flex-1 gap-4 lg:grid-cols-2">
        <section aria-label="발언 기록" className="flex min-h-0 flex-col rounded-lg border bg-card">
          <div className="flex items-baseline gap-2 border-b px-4 py-2.5">
            <h3>발언 기록</h3>
            <span className="text-xs text-muted-foreground">
              {meeting.segments.length > 0 ? `${meeting.segments.length}건` : ''}
            </span>
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto p-2">
            {meeting.segments.length === 0 && (
              <p className="px-2 py-6 text-center text-muted-foreground">아직 기록된 발언이 없습니다.</p>
            )}
            {meeting.segments.map((segment) => (
              <div key={segment.id} data-segment className="flex items-baseline gap-2 rounded-md px-2 py-1 hover:bg-accent">
                <button
                  type="button"
                  disabled={!canPlay}
                  title="이 부분부터 듣기"
                  className="shrink-0 text-xs text-primary tabular-nums enabled:hover:underline disabled:text-muted-foreground"
                  onClick={() => handleSeek(segment.startMs)}
                >
                  {formatClock(segment.startMs)}
                </button>
                <span className="min-w-0 break-words">
                  {segment.speaker !== null && (
                    <span className="mr-1.5 rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground">
                      {speakerLabel(meeting, segment.speaker)}
                    </span>
                  )}
                  {segment.text}
                </span>
              </div>
            ))}
          </div>
        </section>

        <section aria-label="회의록" className="flex min-h-0 flex-col rounded-lg border bg-card">
          <div className="flex items-center gap-2 border-b px-4 py-1.5">
            <h3 className="mr-auto">회의록</h3>
            <Button
              variant="secondary"
              size="sm"
              disabled={!meeting.minutes.trim()}
              onClick={() => {
                void navigator.clipboard.writeText(meeting.minutes)
                toast.success('회의록을 복사했습니다.')
              }}
            >
              복사
            </Button>
          </div>
          <div className="minutes min-h-0 flex-1 overflow-y-auto p-4">
            {meeting.minutes.trim() ? (
              <Markdown>{meeting.minutes}</Markdown>
            ) : (
              <p className="py-6 text-center text-muted-foreground">아직 회의록이 없습니다.</p>
            )}
          </div>
        </section>
      </div>

      <ConfirmDialog
        open={isDeleting}
        title={`"${meeting.title}" 회의를 삭제할까요?`}
        description="녹음 기록과 회의록도 함께 삭제됩니다."
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => void handleDelete()}
        onCancel={() => setIsDeleting(false)}
      />
    </div>
  )
}

/** 포커스를 잃을 때 저장하는 입력란 */
function TextField({
  id,
  label,
  value,
  placeholder,
  className,
  onCommit
}: {
  id: string
  label: string
  value: string
  placeholder?: string
  className?: string
  onCommit: (value: string) => void
}) {
  const [draft, setDraft] = useState(value)
  const [isFocused, setIsFocused] = useState(false)
  // 입력 중이 아닐 때만 바깥에서 바뀐 값을 따라간다.
  const [shown, setShown] = useState(value)
  if (!isFocused && shown !== value) {
    setShown(value)
    setDraft(value)
  }
  return (
    <div className={`flex flex-col gap-1.5 ${className ?? ''}`}>
      <Label htmlFor={id} className="text-muted-foreground">{label}</Label>
      <Input
        id={id}
        value={draft}
        placeholder={placeholder}
        onChange={(event) => setDraft(event.target.value)}
        onFocus={() => setIsFocused(true)}
        onBlur={() => {
          setIsFocused(false)
          setShown(value)
          if (draft !== value) onCommit(draft)
        }}
        onKeyDown={(event) => {
          if (event.key === 'Enter' && !event.nativeEvent.isComposing) event.currentTarget.blur()
        }}
      />
    </div>
  )
}
