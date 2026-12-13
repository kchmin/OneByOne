import { Plus } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { toPlainText } from '@/lib/richtext'
import { cn } from '@/lib/utils'
import { canvasSize, MEMO_COLOR_NAME, MEMO_COLORS, memoColumns, topZ } from '@/memo/memoBoard'
import { Note } from '@/memo/Note'
import type { Memo, MemoColor, MemoPatch } from '@/shared/types'
import { useWork } from '@/work/WorkContext'

/** 검색에서 고른 메모지를 강조해 두는 시간 */
const FLASH_MS = 1800
/** 다른 화면에서 메모가 바뀌었다는 알림이 몰려와도 한 번만 다시 읽는다. */
const RELOAD_DELAY_MS = 300

/** 메모판. 메모지를 판 위에 자유롭게 놓는다. 동작은 기존 앱과 같다. */
export function MemoPage() {
  const work = useWork()
  const [memos, setMemos] = useState<Memo[]>([])
  const [color, setColor] = useState<MemoColor>('yellow')
  /** 방금 만든 메모지 */
  const [freshId, setFreshId] = useState<number | null>(null)
  const [deleting, setDeleting] = useState<Memo | null>(null)
  /** 검색에서 고른 메모지 (주소의 ?focus=번호). 화면에 보이도록 옮겨 가서 잠깐 강조한다. */
  const [searchParams, setSearchParams] = useSearchParams()
  const focusId = Number(searchParams.get('focus')) || null
  const [flashId, setFlashId] = useState<number | null>(null)
  const flashTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  const board = useRef<HTMLDivElement>(null)
  /** 저장이 순서대로 끝나도록 줄을 세운다. (내용 저장 뒤에 할 일 등록이 오도록) */
  const queue = useRef<Promise<unknown>>(Promise.resolve())
  /** 아직 끝나지 않은 저장의 수. 저장하는 동안에는 서버에서 읽은 목록으로 덮어쓰지 않는다. */
  const pending = useRef(0)
  /** 끌고 있는 동안에도 덮어쓰지 않는다. */
  const isDragging = useRef(false)
  const needsReload = useRef(false)

  const reload = useCallback(async () => {
    if (pending.current > 0 || isDragging.current) {
      needsReload.current = true
      return
    }
    try {
      const list = await api.listMemos()
      // 읽는 사이에 저장이나 끌기가 시작됐으면 버리고 나중에 다시 읽는다.
      if (pending.current > 0 || isDragging.current) needsReload.current = true
      else setMemos(list)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }, [])

  /** 미뤄 둔 다시 읽기를 한다. */
  const settle = useCallback(() => {
    if (needsReload.current && pending.current === 0 && !isDragging.current) {
      needsReload.current = false
      void reload()
    }
  }, [reload])

  /** 저장을 줄 세워 차례로 한다. */
  const enqueue = useCallback(
    (action: () => Promise<void>) => {
      pending.current += 1
      queue.current = queue.current.then(async () => {
        try {
          await action()
        } catch (cause) {
          toast.error(errorMessage(cause))
          needsReload.current = true
        } finally {
          pending.current -= 1
          settle()
        }
      })
    },
    [settle]
  )

  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined
    // 처음 읽기도 여기서 한다 (구독과 같은 길을 쓴다).
    timer = setTimeout(() => void reload(), 0)
    // 다른 탭이나 할 일 화면에서 메모가 바뀌면 다시 읽는다.
    const unsubscribe = subscribe('memosChanged', () => {
      clearTimeout(timer)
      timer = setTimeout(() => void reload(), RELOAD_DELAY_MS)
    })
    return () => {
      clearTimeout(timer)
      unsubscribe()
    }
  }, [reload])

  const hasFocusTarget = focusId !== null && memos.some((memo) => memo.id === focusId)
  useEffect(() => {
    if (!hasFocusTarget || focusId === null) return
    const timer = setTimeout(() => {
      board.current?.querySelector(`[data-memo="${focusId}"]`)?.scrollIntoView({ block: 'center', inline: 'center' })
      // 다른 메모지에 가려 있어도 보이도록 맨 앞으로 올린다 (화면에서만).
      setMemos((list) => list.map((memo) => (memo.id === focusId ? { ...memo, z: topZ(list) + 1 } : memo)))
      setFlashId(focusId)
      clearTimeout(flashTimer.current)
      flashTimer.current = setTimeout(() => setFlashId(null), FLASH_MS)
      setSearchParams({}, { replace: true })
    }, 0)
    // 주소를 지우면서 이 효과가 다시 돌아도 강조는 끝까지 보여 준다 (강조를 끄는 타이머는 화면을 떠날 때만 지운다).
    return () => clearTimeout(timer)
  }, [hasFocusTarget, focusId, setSearchParams])
  useEffect(() => () => clearTimeout(flashTimer.current), [])

  const handleChange = useCallback(
    (id: number, patch: MemoPatch) => {
      setMemos((list) => list.map((memo) => (memo.id === id ? { ...memo, ...patch } : memo)))
      enqueue(async () => {
        const saved = await api.updateMemo(id, patch)
        // 입력 중인 글과 끌고 있는 위치·크기를 덮어쓰지 않도록 나머지 값만 맞춘다.
        setMemos((list) =>
          list.map((memo) =>
            memo.id === id ? { ...saved, content: memo.content, x: memo.x, y: memo.y, w: memo.w, h: memo.h } : memo
          )
        )
      })
    },
    [enqueue]
  )

  const handleAdd = async () => {
    try {
      const memo = await api.createMemo({ color }, memoColumns(board.current?.clientWidth ?? window.innerWidth))
      setMemos((list) => (list.some((item) => item.id === memo.id) ? list : [...list, memo]))
      setFreshId(memo.id)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }

  const handleDelete = (memo: Memo) => {
    setMemos((list) => list.filter((item) => item.id !== memo.id))
    enqueue(() => api.deleteMemo(memo.id))
  }

  const handleToTask = (memo: Memo) => {
    enqueue(async () => {
      const linked = await api.memoToTask(memo.id)
      setMemos((list) =>
        list.map((item) => (item.id === memo.id ? { ...item, taskId: linked.taskId, taskStatus: linked.taskStatus } : item))
      )
      toast.success('할 일에 등록했습니다. 이제 이 메모와 할 일의 내용이 함께 바뀝니다.')
    })
  }

  const handleToggleDone = (memo: Memo, isDone: boolean) => {
    if (!memo.taskId) return
    const status = isDone ? 'done' : 'todo'
    setMemos((list) => list.map((item) => (item.id === memo.id ? { ...item, taskStatus: status } : item)))
    void work.patchTask(memo.taskId, { status })
  }

  const handleTidy = () => {
    enqueue(async () => {
      setMemos(await api.tidyMemos(board.current?.clientWidth ?? window.innerWidth))
    })
  }

  const top = topZ(memos)
  const { width, height } = canvasSize(memos)

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center gap-2">
        <h1>메모</h1>
        <span className="mr-auto text-muted-foreground">
          {memos.length}장 · 윗부분을 끌어 옮기고, 오른쪽 아래 모서리를 끌어 크기를 바꿉니다
        </span>
        <Button variant="secondary" disabled={memos.length === 0} onClick={handleTidy}>
          가지런히 정리
        </Button>
        <div role="group" aria-label="새 메모 색" className="flex items-center gap-1.5 px-1">
          {MEMO_COLORS.map((item) => (
            <button
              key={item}
              type="button"
              className={cn('swatch large', `note-${item}`, color === item && 'on')}
              title="새 메모 색"
              aria-label={`새 메모 색: ${MEMO_COLOR_NAME[item]}`}
              aria-pressed={color === item}
              onClick={() => setColor(item)}
            />
          ))}
        </div>
        <Button onClick={() => void handleAdd()}>
          <Plus />
          새 메모
        </Button>
      </header>

      <div className="memo-board" ref={board}>
        {memos.length === 0 && (
          <p className="absolute inset-x-0 top-12 text-center text-muted-foreground">
            메모가 없습니다. 오른쪽 위의 "새 메모"로 붙여 보세요.
          </p>
        )}
        <div className="memo-canvas" style={{ width, height }}>
          {/* 겹치는 순서는 z-index로 정하고, 화면 요소의 순서는 바뀌지 않게 둔다. (입력 중 커서 유지) */}
          {[...memos]
            .sort((a, b) => a.id - b.id)
            .map((memo) => (
              <Note
                key={memo.id}
                memo={memo}
                autoFocus={freshId === memo.id}
                isFlashing={flashId === memo.id}
                onChange={(patch) => handleChange(memo.id, patch)}
                onDelete={() => (toPlainText(memo.content).trim() ? setDeleting(memo) : handleDelete(memo))}
                onToTask={() => handleToTask(memo)}
                onToggleDone={(isDone) => handleToggleDone(memo, isDone)}
                onGrab={() => {
                  // 누른 메모지를 맨 앞으로
                  if (memo.z < top) handleChange(memo.id, { front: true })
                  setMemos((list) => list.map((item) => (item.id === memo.id && item.z < top ? { ...item, z: top + 1 } : item)))
                }}
                onMove={(x, y) => {
                  isDragging.current = true
                  setMemos((list) => list.map((item) => (item.id === memo.id ? { ...item, x, y } : item)))
                }}
                onDrop={(x, y) => {
                  isDragging.current = false
                  handleChange(memo.id, { x, y })
                }}
                onResize={(w, h) => {
                  isDragging.current = true
                  setMemos((list) => list.map((item) => (item.id === memo.id ? { ...item, w, h } : item)))
                }}
                onResizeEnd={(w, h) => {
                  isDragging.current = false
                  handleChange(memo.id, { w, h })
                }}
              />
            ))}
        </div>
      </div>

      <ConfirmDialog
        open={deleting !== null}
        title="이 메모를 삭제할까요?"
        description={deleting?.taskId ? '연결된 할 일은 지워지지 않고 남습니다.' : undefined}
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => {
          if (deleting) handleDelete(deleting)
          setDeleting(null)
        }}
        onCancel={() => setDeleting(null)}
      />
    </div>
  )
}
