import { FileAudio, Plus, Search } from 'lucide-react'
import { useRef, useState, useSyncExternalStore, type ChangeEvent } from 'react'
import { useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { formatDate } from '@/lib/dates'
import { cn } from '@/lib/utils'
import { defaultTitle, meetingMeta } from '@/meeting/format'
import { MeetingDetail } from '@/meeting/MeetingDetail'
import { getRecState, startRecording, subscribeRec } from '@/meeting/recorder'
import { getRecordingPrefs } from '@/meeting/recordingPrefs'
import { useMeetings } from '@/meeting/useMeetings'

/** 가져올 수 있는 녹음·영상 파일 (기존 앱의 파일 고르기 창과 같다). 다른 파일도 고를 수는 있다. */
const AUDIO_TYPES = 'audio/*,video/*,.mp3,.m4a,.wav,.aac,.ogg,.opus,.flac,.wma,.amr,.3gp,.webm,.mp4,.mkv,.mov,.avi'

/** 회의: 왼쪽에 목록(찾기), 오른쪽에 고른 회의. 주소는 /meetings 와 /meetings/번호 */
export function MeetingsPage() {
  const navigate = useNavigate()
  const params = useParams()
  const selectedId = params.id && /^\d+$/.test(params.id) ? Number(params.id) : null
  const [query, setQuery] = useState('')
  const { meetings, isLoaded, reload } = useMeetings(query)

  const isRecBusy = useSyncExternalStore(subscribeRec, getRecState).phase !== 'idle'
  const fileInput = useRef<HTMLInputElement>(null)
  /** 올리고 있는 파일: [지금 몇 번째, 모두 몇 개] */
  const [uploading, setUploading] = useState<[number, number] | null>(null)

  /** @param record 만들자마자 녹음을 시작할지 */
  const handleCreate = async (record: boolean) => {
    try {
      const meeting = await api.createMeeting({ title: defaultTitle(new Date()) })
      setQuery('')
      await reload()
      void navigate(`/meetings/${meeting.id}`)
      // 녹음을 시작하지 못하면 화면 틀이 이유를 알린다.
      if (record) await startRecording(meeting.id, getRecordingPrefs()).catch(() => undefined)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  /** 고른 파일을 하나씩 올린다. 서버는 올린 순서대로 받아 적는다. */
  const handleImport = async (event: ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(event.target.files ?? [])
    // 같은 파일을 다시 고를 수 있게 비운다.
    event.target.value = ''
    if (!files.length) return
    let first: number | null = null
    try {
      for (const [index, file] of files.entries()) {
        setUploading([index + 1, files.length])
        const { id } = await api.importAudio(file)
        first ??= id
      }
    } catch (cause) {
      toast.error(errorMessage(cause))
    } finally {
      setUploading(null)
    }
    if (first === null) return
    setQuery('')
    await reload()
    void navigate(`/meetings/${first}`)
  }

  return (
    <div className="flex h-full">
      <aside aria-label="회의 목록" className="flex w-72 shrink-0 flex-col gap-3 border-r p-3">
        <Button disabled={isRecBusy} onClick={() => void handleCreate(true)}>
          <span className="rec-dot" />
          바로 녹음 시작
        </Button>
        <Button variant="secondary" onClick={() => void handleCreate(false)}>
          <Plus />
          새 회의 등록
        </Button>
        <Button variant="secondary" disabled={uploading !== null} onClick={() => fileInput.current?.click()}>
          <FileAudio />
          {uploading ? `파일 올리는 중… (${uploading[0]}/${uploading[1]})` : '녹음 파일 가져오기'}
        </Button>
        <input
          ref={fileInput}
          type="file"
          multiple
          hidden
          aria-label="가져올 녹음 파일"
          accept={AUDIO_TYPES}
          onChange={(event) => void handleImport(event)}
        />
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            type="search"
            aria-label="회의 검색"
            className="pl-8"
            placeholder="회의 검색 (제목, 장소, 참석자, 내용)"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>
        <nav className="-mx-1 flex min-h-0 flex-1 flex-col gap-0.5 overflow-y-auto px-1">
          {isLoaded && meetings.length === 0 && (
            <p className="px-2 py-6 text-center text-muted-foreground">
              {query ? '검색 결과가 없습니다.' : '등록된 회의가 없습니다.'}
            </p>
          )}
          {meetings.map((meeting) => (
            <button
              key={meeting.id}
              type="button"
              data-meeting={meeting.id}
              aria-current={meeting.id === selectedId ? 'page' : undefined}
              className={cn(
                'flex flex-col items-start gap-0.5 rounded-md px-2.5 py-2 text-left hover:bg-accent',
                meeting.id === selectedId && 'bg-accent'
              )}
              onClick={() => void navigate(`/meetings/${meeting.id}`)}
            >
              <span className="flex w-full items-center gap-1.5 font-medium">
                {meeting.status === 'recording' && <span aria-label="녹음 중" className="size-2 shrink-0 rounded-full bg-destructive" />}
                <span className="truncate">{meeting.title}</span>
              </span>
              <span className="w-full truncate text-xs text-muted-foreground">
                {formatDate(meeting.startedAt)}
                {meeting.place ? ` · ${meeting.place}` : ''}
              </span>
              <span className="text-xs text-muted-foreground">{meetingMeta(meeting)}</span>
            </button>
          ))}
        </nav>
      </aside>

      <div className="min-w-0 flex-1 overflow-y-auto">
        {selectedId === null ? (
          <div className="flex h-full flex-col items-center justify-center gap-2 p-6 text-center">
            <h2>회의를 골라 주세요</h2>
            <p className="text-muted-foreground">왼쪽에서 회의를 고르거나, 새 회의를 등록하거나, 녹음 파일을 가져옵니다.</p>
          </div>
        ) : (
          <MeetingDetail key={selectedId} id={selectedId} onDeleted={() => void navigate('/meetings', { replace: true })} />
        )}
      </div>
    </div>
  )
}
