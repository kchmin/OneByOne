import { useState } from 'react'
import type { Meeting } from '@/shared/types'
import { speakerClass, speakerLabel } from './format'

type Props = {
  meeting: Meeting
  /** 발언 기록에 나온 발언자 번호 (작은 것부터) */
  speakers: number[]
  /** 이름을 정했을 때. 빈 이름이면 이름을 지운다. */
  onRename: (speaker: number, name: string) => void
}

/** 발언자 이름표 줄. 이름표를 누르면 이름을 정한다. (참석자 이름을 골라 넣을 수 있다) */
export function SpeakerBar({ meeting, speakers, onRename }: Props) {
  const [renaming, setRenaming] = useState<number | null>(null)
  const [draft, setDraft] = useState('')
  const listId = `attendees-${meeting.id}`

  const commit = (speaker: number) => {
    if (renaming !== speaker) return
    setRenaming(null)
    if (draft.trim() === (meeting.speakerNames[speaker] ?? '')) return
    onRename(speaker, draft)
  }

  return (
    <div className="flex flex-wrap items-center gap-1.5 border-b px-4 py-2" data-speakers>
      {speakers.map((speaker) =>
        renaming === speaker ? (
          <span key={speaker} className={`${speakerClass(speaker)} px-1`}>
            <input
              autoFocus
              aria-label={`화자 ${speaker}의 이름`}
              className="w-32 rounded-full bg-background px-2 py-0.5 text-foreground outline-none"
              list={listId}
              placeholder={`화자 ${speaker}의 이름`}
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              onKeyDown={(event) => {
                // 한글을 조합하는 중의 Enter는 글자를 확정하는 것이다.
                if (event.nativeEvent.isComposing) return
                if (event.key === 'Enter') commit(speaker)
                if (event.key === 'Escape') setRenaming(null)
              }}
              onBlur={() => commit(speaker)}
            />
          </span>
        ) : (
          <button
            key={speaker}
            type="button"
            className={`${speakerClass(speaker)} cursor-pointer`}
            title="눌러서 이름 정하기"
            onClick={() => {
              setDraft(meeting.speakerNames[speaker] ?? '')
              setRenaming(speaker)
            }}
          >
            {speakerLabel(meeting, speaker)}
          </button>
        )
      )}
      <datalist id={listId}>
        {meeting.attendees.map((name) => (
          <option key={name} value={name} />
        ))}
      </datalist>
      <span className="text-xs text-muted-foreground">
        눌러서 이름을 정하고, 회의록 "다시 생성"을 누르면 회의록에도 반영됩니다
      </span>
    </div>
  )
}
