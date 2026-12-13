import { useCallback, useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { subscribe } from '@/api/events'
import type { MeetingSummary } from '@/shared/types'

/** 글자를 치는 동안에는 잠시 기다렸다가 찾는다. */
const SEARCH_DELAY_MS = 200

/**
 * 회의 목록 (최근 회의부터). 회의가 바뀌면 다시 읽는다.
 * @param query 찾을 말. 비어 있으면 모두
 */
export function useMeetings(query = ''): { meetings: MeetingSummary[]; isLoaded: boolean; reload: () => Promise<void> } {
  const [meetings, setMeetings] = useState<MeetingSummary[]>([])
  const [isLoaded, setIsLoaded] = useState(false)
  const latestQuery = useRef(query)
  useEffect(() => {
    latestQuery.current = query
  })
  /** 가장 최근 요청의 번호. 늦게 도착한 이전 결과를 버리는 데 쓴다. */
  const ticket = useRef(0)

  const reload = useCallback(async () => {
    const mine = ++ticket.current
    try {
      const list = await api.listMeetings(latestQuery.current)
      if (mine !== ticket.current) return
      setMeetings(list)
      setIsLoaded(true)
    } catch (cause) {
      toast.error(errorMessage(cause))
    }
  }, [])

  useEffect(() => {
    const timer = setTimeout(() => void reload(), query ? SEARCH_DELAY_MS : 0)
    return () => clearTimeout(timer)
  }, [query, reload])

  useEffect(() => subscribe('meetingChanged', () => void reload()), [reload])

  return { meetings, isLoaded, reload }
}
