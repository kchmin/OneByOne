import { Pin, X } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { RichText } from '@/components/RichText'
import { toPlainText } from '@/lib/richtext'
import { cn } from '@/lib/utils'
import type { Memo, MemoPatch } from '@/shared/types'
import { STATUS_LABEL } from '@/work/WorkContext'
import { clampSize, MEMO_COLOR_NAME, MEMO_COLORS, stackOrder } from './memoBoard'

/** 입력을 멈춘 뒤 저장할 때까지 기다리는 시간 */
const SAVE_DELAY_MS = 600

type Props = {
  memo: Memo
  /** 방금 만든 메모지는 바로 글을 쓸 수 있게 한다. */
  autoFocus: boolean
  /** 검색에서 골라 잠깐 강조하는 중인지 */
  isFlashing: boolean
  onChange: (patch: MemoPatch) => void
  onDelete: () => void
  onToTask: () => void
  onToggleDone: (isDone: boolean) => void
  /** 메모지를 눌렀을 때 (맨 앞으로 가져온다) */
  onGrab: () => void
  onMove: (x: number, y: number) => void
  /** 놓은 자리. 마지막 이동이 화면에 반영되기 전에 손을 떼도 정확한 위치가 저장되게 직접 넘긴다. */
  onDrop: (x: number, y: number) => void
  onResize: (w: number, h: number) => void
  onResizeEnd: (w: number, h: number) => void
}

/** 메모판의 메모지 한 장 */
export function Note({
  memo,
  autoFocus,
  isFlashing,
  onChange,
  onDelete,
  onToTask,
  onToggleDone,
  onGrab,
  onMove,
  onDrop,
  onResize,
  onResizeEnd
}: Props) {
  const [text, setText] = useState(memo.content)
  const [isMoving, setIsMoving] = useState(false)
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const latest = useRef({ text, onChange })
  useEffect(() => {
    latest.current = { text, onChange }
  })
  const drag = useRef<{ px: number; py: number; x: number; y: number; lastX: number; lastY: number } | null>(null)
  const resize = useRef<{ px: number; py: number; w: number; h: number; lastW: number; lastH: number } | null>(null)

  // 입력을 멈추면 잠시 뒤 저장한다.
  const handleInput = (value: string) => {
    setText(value)
    latest.current.text = value
    if (timer.current) clearTimeout(timer.current)
    timer.current = setTimeout(() => {
      timer.current = null
      onChange({ content: value })
    }, SAVE_DELAY_MS)
  }
  /** 기다리던 저장을 바로 한다. */
  const flush = () => {
    if (!timer.current) return
    clearTimeout(timer.current)
    timer.current = null
    latest.current.onChange({ content: latest.current.text })
  }
  // 화면을 떠날 때 아직 저장하지 않은 글을 저장한다.
  useEffect(
    () => () => {
      if (!timer.current) return
      clearTimeout(timer.current)
      latest.current.onChange({ content: latest.current.text })
    },
    []
  )

  const isDone = memo.taskStatus === 'done'
  const label = toPlainText(text).trim().split('\n')[0].slice(0, 30) || '빈 메모'

  return (
    <div
      data-memo={memo.id}
      role="group"
      aria-label={`메모: ${label}`}
      className={cn('note', `note-${memo.color}`, `tilt-${memo.id % 3}`, memo.pinned && 'pinned', isFlashing && 'flash', isMoving && 'moving', isDone && 'task-done')}
      style={{ left: memo.x, top: memo.y, width: memo.w, height: memo.h, zIndex: stackOrder(memo, isMoving) }}
      onPointerDown={onGrab}
    >
      <div
        className="note-grip"
        title="끌어서 옮기기"
        onPointerDown={(e) => {
          if ((e.target as HTMLElement).closest('button')) return
          e.currentTarget.setPointerCapture(e.pointerId)
          drag.current = { px: e.clientX, py: e.clientY, x: memo.x, y: memo.y, lastX: memo.x, lastY: memo.y }
          setIsMoving(true)
        }}
        onPointerMove={(e) => {
          const d = drag.current
          if (!d) return
          d.lastX = Math.max(0, d.x + e.clientX - d.px)
          d.lastY = Math.max(0, d.y + e.clientY - d.py)
          onMove(d.lastX, d.lastY)
        }}
        onPointerUp={(e) => {
          const d = drag.current
          if (!d) return
          drag.current = null
          setIsMoving(false)
          onDrop(Math.max(0, d.x + e.clientX - d.px), Math.max(0, d.y + e.clientY - d.py))
        }}
        // 창이 포커스를 잃는 등으로 끌기가 중간에 끊겨도, 마지막으로 옮긴 자리를 저장하고 끝낸다.
        onLostPointerCapture={() => {
          const d = drag.current
          if (!d) return
          drag.current = null
          setIsMoving(false)
          onDrop(d.lastX, d.lastY)
        }}
      >
        <button
          type="button"
          className={cn('note-pin', memo.pinned && 'on')}
          title={memo.pinned ? '고정 해제' : '항상 맨 위에 보이게 고정'}
          aria-label={memo.pinned ? '고정 해제' : '항상 맨 위에 보이게 고정'}
          aria-pressed={memo.pinned}
          onClick={() => onChange({ pinned: !memo.pinned })}
        >
          <Pin />
        </button>
        <button type="button" className="note-x ml-auto" title="삭제" aria-label="메모 삭제" onClick={onDelete}>
          <X />
        </button>
      </div>
      {memo.taskId && (
        <label className="note-task" title="할 일과 연결된 메모입니다. 내용을 고치면 할 일도 함께 바뀝니다.">
          <input type="checkbox" checked={isDone} onChange={(e) => onToggleDone(e.target.checked)} />
          <span>할 일 · {STATUS_LABEL[memo.taskStatus ?? 'todo']}</span>
        </label>
      )}
      <RichText
        className="rich-note"
        label="메모 내용"
        autoFocus={autoFocus}
        placeholder="메모를 적어 보세요"
        value={memo.content}
        onChange={handleInput}
        onBlur={flush}
      />
      <div className="note-foot">
        {MEMO_COLORS.map((color) => (
          <button
            key={color}
            type="button"
            className={cn('swatch', `note-${color}`, memo.color === color && 'on')}
            title="색 바꾸기"
            aria-label={`${MEMO_COLOR_NAME[color]}으로 바꾸기`}
            aria-pressed={memo.color === color}
            onClick={() => onChange({ color })}
          />
        ))}
        {!memo.taskId && (
          <button
            type="button"
            className="note-action ml-auto"
            disabled={!toPlainText(text).trim()}
            title="첫 줄을 제목으로 할 일에 등록하고 이 메모와 연결합니다"
            onClick={() => {
              flush()
              onToTask()
            }}
          >
            할 일로
          </button>
        )}
      </div>
      <div
        className="note-resize"
        title="끌어서 크기 조절"
        onPointerDown={(e) => {
          e.stopPropagation()
          e.currentTarget.setPointerCapture(e.pointerId)
          resize.current = { px: e.clientX, py: e.clientY, w: memo.w, h: memo.h, lastW: memo.w, lastH: memo.h }
        }}
        onPointerMove={(e) => {
          const r = resize.current
          if (!r) return
          r.lastW = clampSize(r.w + e.clientX - r.px)
          r.lastH = clampSize(r.h + e.clientY - r.py)
          onResize(r.lastW, r.lastH)
        }}
        onPointerUp={(e) => {
          const r = resize.current
          if (!r) return
          resize.current = null
          onResizeEnd(clampSize(r.w + e.clientX - r.px), clampSize(r.h + e.clientY - r.py))
        }}
        onLostPointerCapture={() => {
          const r = resize.current
          if (!r) return
          resize.current = null
          onResizeEnd(r.lastW, r.lastH)
        }}
      />
    </div>
  )
}
