import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { Square } from 'lucide-react'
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
import { cn } from '@/lib/utils'
import { Textarea } from '@/components/ui/textarea'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import type { ImportState, Meeting, MeetingJobState, MeetingPatch, MinutesState, Segment } from '@/shared/types'
import { formatClock, speakerClass, speakerLabel } from './format'
import { getRecState, startRecording, stopRecording, subscribeRec, togglePause } from './recorder'
import { getRecordingPrefs } from './recordingPrefs'
import { MailPane } from './MailPane'
import { SpeakerBar } from './SpeakerBar'
import { useSttStatus } from './useSttStatus'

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
  const rec = useSyncExternalStore(subscribeRec, getRecState)
  /** 가져온 녹음 파일의 처리 상태 */
  const [importState, setImportState] = useState<ImportState | null>(null)
  /** 회의록을 쓰는 상태 (쓰는 중인 글) */
  const [minutesState, setMinutesState] = useState<MinutesState | null>(null)
  /** 회의록을 직접 고치는 중이면 고치고 있는 글 */
  const [draft, setDraft] = useState<string | null>(null)
  const [isConfirmingRegenerate, setIsConfirmingRegenerate] = useState(false)
  /** 이 회의에서 도는 작업(발언자 구분 등)의 상태 */
  const [jobs, setJobs] = useState<Partial<Record<MeetingJobState['job'], MeetingJobState>>>({})
  /** 오른쪽 칸에 보이는 것: 회의록 또는 결과 메일 */
  const [paneTab, setPaneTab] = useState<'minutes' | 'mail'>('minutes')
  /** 발언자 구분에 줄 인원수. 0이면 자동 */
  const [speakerCount, setSpeakerCount] = useState(0)
  const stt = useSttStatus()
  /** 녹음을 시작할 때 고른 소리 (녹음 줄의 안내에 쓴다) */
  const [audioSource, setAudioSource] = useState(() => getRecordingPrefs().audioSource)
  /** 발언 기록의 끝. 녹음 중에 새 문장이 오면 여기까지 내린다. */
  const transcriptEnd = useRef<HTMLDivElement>(null)
  /** 이 화면에서 회의를 지우는 중. 지웠다는 알림을 받고 다시 읽지 않게 한다. */
  const isRemoving = useRef(false)

  const reload = useCallback(async () => {
    try {
      setMeeting(await api.getMeeting(id))
    } catch (cause) {
      // 없는 회의(404)는 알림 대신 화면에 적는다. 보고 있던 회의가 다른 곳에서 지워진 경우도 같다.
      const isMissing = cause instanceof ApiError && cause.status === 404
      setMeeting((current) => (isMissing ? null : (current ?? null)))
      if (!isMissing) toast.error(errorMessage(cause))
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
    let ignore = false
    api.getImportState(id).then(
      (state) => !ignore && setImportState((current) => current ?? state),
      () => undefined
    )
    api.getMinutesState(id).then(
      (state) => !ignore && setMinutesState((current) => current ?? state),
      () => undefined
    )
    api.getMeetingJobs(id).then(
      (list) => !ignore && setJobs((current) => ({ ...Object.fromEntries(list.map((job) => [job.job, job])), ...current })),
      () => undefined
    )
    const offJob = subscribe<MeetingJobState>('meetingJob', (state) => {
      if (state.meetingId === id) setJobs((current) => ({ ...current, [state.job]: state }))
    })
    const offMinutes = subscribe<MinutesState>('minutes', (state) => {
      if (state.meetingId === id) setMinutesState(state)
    })
    const offImport = subscribe<ImportState>('import', (state) => {
      if (state.meetingId === id) setImportState(state)
    })
    // 녹음 중이거나 가져온 파일에서 받아 적은 문장
    const offSegment = subscribe<Segment>('segment', (segment) => {
      if (segment.meetingId !== id) return
      setMeeting((current) =>
        current && !current.segments.some((item) => item.id === segment.id)
          ? { ...current, segments: [...current.segments, segment] }
          : current
      )
    })
    return () => {
      clearTimeout(timer)
      unsubscribe()
      offSegment()
      offImport()
      offMinutes()
      offJob()
      ignore = true
    }
  }, [id, reload])

  const segmentCount = meeting?.segments.length ?? 0
  const isRecordingHere = rec.meetingId === id && rec.phase !== 'idle'
  /** 가져온 파일을 받아 적는 중 (재생용 파일도 아직 만들어지는 중) */
  const isTranscribingFile = importState?.phase === 'waiting' || importState?.phase === 'transcribing'
  useEffect(() => {
    if ((isRecordingHere || isTranscribingFile) && segmentCount > 0) transcriptEnd.current?.scrollIntoView({ block: 'nearest' })
  }, [isRecordingHere, isTranscribingFile, segmentCount])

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

  const canPlay = meeting.hasAudio && meeting.status === 'done' && !isTranscribingFile
  const isRecordingElsewhere = rec.phase !== 'idle' && rec.meetingId !== id
  const canRecord = !meeting.hasAudio && meeting.segments.length === 0
  const isDiarizing = jobs.diarize?.running ?? false
  const speakers = [...new Set(meeting.segments.map((segment) => segment.speaker).filter((n): n is number => n !== null))].sort(
    (x, y) => x - y
  )
  const isGenerating = minutesState?.running ?? false
  const paneTabs = (
    <div role="tablist" aria-label="오른쪽 칸" className="flex gap-1 rounded-md bg-secondary p-1">
      {(['minutes', 'mail'] as const).map((tab) => (
        <button
          key={tab}
          role="tab"
          aria-selected={paneTab === tab}
          className={cn(
            'h-7 rounded-sm px-3 text-[13px] text-muted-foreground',
            paneTab === tab && 'bg-background text-foreground shadow-sm'
          )}
          onClick={() => setPaneTab(tab)}
        >
          {tab === 'minutes' ? '회의록' : `결과 메일${meeting.followupMail.trim() && paneTab !== 'mail' ? ' ●' : ''}`}
        </button>
      ))}
    </div>
  )
  // 쓰는 중에는 쓰고 있는 글을, 아니면 저장된 회의록을 보여 준다.
  const minutesText = isGenerating ? (minutesState?.text ?? '') : meeting.minutes

  const handleRegenerate = async () => {
    setIsConfirmingRegenerate(false)
    setDraft(null)
    try {
      await api.regenerateMinutes(id)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }
  const isRecActive = rec.phase === 'recording' || rec.phase === 'paused'

  const handleStart = async () => {
    const prefs = getRecordingPrefs()
    setAudioSource(prefs.audioSource)
    try {
      await startRecording(id, prefs)
      await reload()
    } catch {
      // 오류 내용은 녹음 상태를 통해 화면 틀이 알린다.
    }
  }

  const handleStop = async () => {
    try {
      const result = await stopRecording()
      if (result) setMeeting(result)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  const recNote =
    rec.phase === 'starting'
      ? '녹음 준비 중…'
      : rec.phase === 'paused'
        ? '일시정지됨'
        : rec.phase === 'stopping'
          ? '남은 발언을 받아 적고 저장하는 중…'
          : stt.state === 'starting'
            ? '음성 인식 엔진 준비 중…'
            : stt.state === 'error'
              ? `음성 인식 오류: ${stt.error ?? ''}`
              : stt.state === 'ready' && audioSource === 'system'
                ? 'PC에서 재생되는 소리를 녹음하는 중'
                : stt.state === 'ready' && audioSource === 'both'
                  ? '마이크와 PC 소리를 함께 녹음하는 중'
                  : ''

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
          <Button
            variant="ghost"
            className="text-destructive hover:text-destructive"
            disabled={isRecordingHere || isTranscribingFile}
            title={
              isRecordingHere
                ? '녹음 중인 회의는 삭제할 수 없습니다.'
                : isTranscribingFile
                  ? '녹음 파일을 처리하는 중에는 삭제할 수 없습니다.'
                  : undefined
            }
            onClick={() => setIsDeleting(true)}
          >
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

      <section
        aria-label="녹음"
        className={`flex min-h-12 flex-wrap items-center gap-3 rounded-lg border bg-card px-4 py-2 ${isRecordingHere ? 'border-destructive/50' : ''}`}
      >
        {isRecordingHere ? (
          <>
            <span className={`rec-dot ${rec.phase === 'recording' ? 'live' : ''}`} />
            <span className="font-semibold tabular-nums" data-rec-time>{formatClock(rec.elapsedMs)}</span>
            <div className="h-1.5 w-32 overflow-hidden rounded-full bg-secondary" role="meter" aria-label="소리 크기">
              <div className="h-full bg-success transition-[width] duration-100" style={{ width: `${Math.round(rec.level * 100)}%` }} />
            </div>
            <span className="text-muted-foreground" data-rec-note>{recNote}</span>
            <div className="flex-1" />
            <Button variant="secondary" disabled={!isRecActive} onClick={togglePause}>
              {rec.phase === 'paused' ? '다시 녹음' : '일시정지'}
            </Button>
            <Button variant="destructive" disabled={!isRecActive} onClick={() => void handleStop()}>
              <Square className="fill-current" />
              녹음 종료
            </Button>
          </>
        ) : canRecord ? (
          <>
            <Button disabled={isRecordingElsewhere} onClick={() => void handleStart()}>
              <span className="rec-dot" />
              녹음 시작
            </Button>
            <span className="text-muted-foreground">
              {isRecordingElsewhere
                ? '다른 회의를 녹음하고 있습니다.'
                : '녹음을 시작하면 발언이 실시간으로 기록되고 회의록이 정리됩니다.'}
            </span>
          </>
        ) : isTranscribingFile ? (
          <>
            <span className="font-semibold">녹음 파일 처리 중</span>
            <div
              className="h-1.5 w-56 overflow-hidden rounded-full bg-secondary"
              role="progressbar"
              aria-label="받아 적기 진행률"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={Math.round((importState?.progress ?? 0) * 100)}
            >
              <div
                className="h-full bg-primary transition-[width] duration-300"
                style={{ width: `${Math.round((importState?.progress ?? 0) * 100)}%` }}
              />
            </div>
            <span className="text-muted-foreground" data-import-note>
              {importState?.phase === 'waiting'
                ? '앞선 파일을 처리한 뒤 시작합니다.'
                : `발언을 받아 적는 중… ${Math.round((importState?.progress ?? 0) * 100)}%`}
            </span>
          </>
        ) : (
          <>
            <span className="font-semibold">녹음본</span>
            {canPlay ? (
              <audio ref={audio} className="h-9 min-w-64 flex-1" controls preload="metadata" src={api.meetingAudioUrl(id)} />
            ) : (
              <span className="text-muted-foreground">
                {meeting.status === 'recording' ? '녹음하고 있습니다.' : '녹음 파일이 없습니다.'}
              </span>
            )}
          </>
        )}
      </section>
      {importState?.phase === 'error' && (
        <p role="alert" className="rounded-lg border border-destructive/50 px-4 py-2 text-destructive">
          녹음 파일을 처리하지 못했습니다. {importState.error}
        </p>
      )}

      <div className="grid min-h-72 flex-1 gap-4 lg:grid-cols-2">
        <section aria-label="발언 기록" className="flex min-h-0 flex-col rounded-lg border bg-card">
          <div className="flex min-h-11 flex-wrap items-center gap-2 border-b px-4 py-1.5">
            <h3>발언 기록</h3>
            <span className="text-xs text-muted-foreground">
              {meeting.segments.length > 0 ? `${meeting.segments.length}건` : ''}
            </span>
            {isDiarizing && (
              <span role="status" className="rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground">
                발언자 구분 중…
              </span>
            )}
            <div className="flex-1" />
            {meeting.hasAudio && meeting.segments.length > 0 && (
              <>
                <Select
                  value={String(speakerCount)}
                  disabled={isDiarizing || isRecordingHere || isTranscribingFile}
                  onValueChange={(value) => setSpeakerCount(Number(value))}
                >
                  <SelectTrigger
                    size="sm"
                    aria-label="발언자 수"
                    title="발언자 수를 알면 골라 주세요. 더 정확해집니다."
                  >
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="0">인원 자동</SelectItem>
                    {[1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map((count) => (
                      <SelectItem key={count} value={String(count)}>{count}명</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <Button
                  variant="secondary"
                  size="sm"
                  disabled={isDiarizing || isRecordingHere || isTranscribingFile}
                  title="녹음의 목소리를 비교해 누가 말했는지 나눕니다. 붙여 둔 이름은 지워지고 번호가 새로 매겨집니다."
                  onClick={() =>
                    void api
                      .diarize(id, speakerCount || undefined)
                      .catch((cause: unknown) => toast.error(errorMessage(cause)))
                  }
                >
                  {speakers.length > 0 ? '발언자 다시 구분' : '발언자 구분'}
                </Button>
              </>
            )}
          </div>
          {jobs.diarize?.error && !isDiarizing && (
            <p role="alert" className="border-b px-4 py-2 text-destructive">
              {jobs.diarize.error}
            </p>
          )}
          {speakers.length > 0 && (
            <SpeakerBar
              meeting={meeting}
              speakers={speakers}
              onRename={(speaker, name) =>
                void api.renameSpeaker(id, speaker, name).then(setMeeting, (cause: unknown) => toast.error(errorMessage(cause)))
              }
            />
          )}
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
                    <span className={`${speakerClass(segment.speaker)} mr-1.5`}>{speakerLabel(meeting, segment.speaker)}</span>
                  )}
                  {segment.text}
                </span>
              </div>
            ))}
            <div ref={transcriptEnd} />
          </div>
        </section>

        {paneTab === 'mail' ? (
          <MailPane meeting={meeting} job={jobs.mail} isGenerating={isGenerating} tabs={paneTabs} onSaved={setMeeting} />
        ) : (
        <section aria-label="회의록" className="flex min-h-0 flex-col rounded-lg border bg-card">
          <div className="flex min-h-11 flex-wrap items-center gap-2 border-b px-4 py-1.5">
            {paneTabs}
            {isGenerating && (
              <span role="status" className="rounded-sm bg-secondary px-1.5 py-0.5 text-xs text-muted-foreground">
                정리 중…
              </span>
            )}
            <div className="flex-1" />
            {draft !== null ? (
              <>
                <Button variant="secondary" size="sm" onClick={() => setDraft(null)}>
                  취소
                </Button>
                <Button
                  size="sm"
                  onClick={() => {
                    setDraft(null)
                    void handleUpdate({ minutes: draft })
                  }}
                >
                  저장
                </Button>
              </>
            ) : (
              <>
                <Button
                  variant="secondary"
                  size="sm"
                  disabled={isGenerating || isRecordingHere}
                  onClick={() => setDraft(meeting.minutes)}
                >
                  편집
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  disabled={isGenerating || isRecordingHere || isTranscribingFile || meeting.segments.length === 0}
                  onClick={() => (meeting.minutes.trim() ? setIsConfirmingRegenerate(true) : void handleRegenerate())}
                >
                  다시 생성
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  disabled={isGenerating || !/할\s*일/.test(meeting.minutes)}
                  title="회의록의 '할 일' 항목을 할 일 목록에 등록합니다"
                  onClick={() =>
                    void api.importMeetingTasks(id).then(
                      (count) =>
                        toast.success(
                          count > 0
                            ? `할 일 ${count}건을 등록했습니다. 할 일·칸반 화면에서 볼 수 있습니다.`
                            : '새로 등록할 할 일이 없습니다.'
                        ),
                      (cause: unknown) => toast.error(errorMessage(cause))
                    )
                  }
                >
                  할 일 등록
                </Button>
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
                {isRecordingHere ? (
                  <Button variant="secondary" size="sm" disabled>
                    내보내기
                  </Button>
                ) : (
                  <Button variant="secondary" size="sm" asChild>
                    <a href={api.minutesExportUrl(id)} download>
                      내보내기
                    </a>
                  </Button>
                )}
              </>
            )}
          </div>
          {minutesState?.error && !isGenerating && (
            <p role="alert" className="border-b px-4 py-2 text-destructive">
              {minutesState.error}
            </p>
          )}
          {draft !== null ? (
            <Textarea
              aria-label="회의록 편집"
              className="min-h-0 flex-1 resize-none rounded-none border-0 p-4 font-mono shadow-none focus-visible:ring-0"
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
            />
          ) : (
            <div className="minutes min-h-0 flex-1 overflow-y-auto p-4" data-minutes>
              {minutesText.trim() ? (
                <Markdown>{minutesText}</Markdown>
              ) : (
                <p className="py-6 text-center text-muted-foreground">
                  {isGenerating
                    ? '회의록을 정리하고 있습니다…'
                    : isRecordingHere
                      ? '발언이 어느 정도 쌓이면 자동으로 정리됩니다.'
                      : '아직 회의록이 없습니다.'}
                </p>
              )}
            </div>
          )}
        </section>
        )}
      </div>

      <ConfirmDialog
        open={isConfirmingRegenerate}
        title="회의록을 다시 만들까요?"
        description="발언 기록으로 회의록을 다시 만듭니다. 지금 회의록은 지워집니다."
        confirmLabel="다시 생성"
        isDestructive
        onConfirm={() => void handleRegenerate()}
        onCancel={() => setIsConfirmingRegenerate(false)}
      />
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
