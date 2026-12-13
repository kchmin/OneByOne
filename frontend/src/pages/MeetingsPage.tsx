import { Plus, Search } from 'lucide-react'
import { useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { formatDate } from '@/lib/dates'
import { cn } from '@/lib/utils'
import { defaultTitle, meetingMeta } from '@/meeting/format'
import { MeetingDetail } from '@/meeting/MeetingDetail'
import { useMeetings } from '@/meeting/useMeetings'

/** 회의: 왼쪽에 목록(찾기), 오른쪽에 고른 회의. 주소는 /meetings 와 /meetings/번호 */
export function MeetingsPage() {
  const navigate = useNavigate()
  const params = useParams()
  const selectedId = params.id && /^\d+$/.test(params.id) ? Number(params.id) : null
  const [query, setQuery] = useState('')
  const { meetings, isLoaded, reload } = useMeetings(query)

  const handleCreate = async () => {
    try {
      const meeting = await api.createMeeting({ title: defaultTitle(new Date()) })
      setQuery('')
      await reload()
      void navigate(`/meetings/${meeting.id}`)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  return (
    <div className="flex h-full">
      <aside aria-label="회의 목록" className="flex w-72 shrink-0 flex-col gap-3 border-r p-3">
        <Button onClick={() => void handleCreate()}>
          <Plus />
          새 회의 등록
        </Button>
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
            <p className="text-muted-foreground">왼쪽에서 회의를 고르거나 "새 회의 등록"으로 회의를 등록합니다.</p>
          </div>
        ) : (
          <MeetingDetail key={selectedId} id={selectedId} onDeleted={() => void navigate('/meetings', { replace: true })} />
        )}
      </div>
    </div>
  )
}
