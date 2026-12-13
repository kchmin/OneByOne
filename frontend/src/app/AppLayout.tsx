import { Search, Settings } from 'lucide-react'
import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { subscribe } from '@/api/events'
import { ThemeToggle } from '@/components/ThemeToggle'
import {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupContent,
  SidebarHeader,
  SidebarInset,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarProvider,
  SidebarTrigger
} from '@/components/ui/sidebar'
import { toast } from 'sonner'
import { formatClock } from '@/meeting/format'
import { clearRecError, getRecState, subscribeRec } from '@/meeting/recorder'
import type { SearchResult } from '@/shared/types'
import { EventDialog } from '@/work/EventDialog'
import { TaskDialog } from '@/work/TaskDialog'
import { useWork } from '@/work/WorkContext'
import { AlertPanel } from './AlertPanel'
import type { LayoutContext } from './layoutContext'
import { MENU } from './menu'
import { resultPath } from './search'
import { SearchPalette } from './SearchPalette'
import { SettingsDialog } from './SettingsDialog'
import { useServerStatus, type ServerStatus } from './useServerStatus'

const STATUS_TEXT: Record<ServerStatus, string> = {
  checking: '서버 확인 중',
  ok: '서버 연결됨',
  down: '서버 연결 끊김'
}

const STATUS_DOT: Record<ServerStatus, string> = {
  checking: 'bg-subtle-foreground',
  ok: 'bg-success',
  down: 'bg-destructive'
}

const isCurrent = (path: string, pathname: string) =>
  path === '/' ? pathname === '/' : pathname === path || pathname.startsWith(`${path}/`)

/** 앱의 화면 틀: 왼쪽 메뉴, 위쪽 줄, 가운데 화면 */
export function AppLayout() {
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const work = useWork()
  /** 검색에서 고른 할 일과 일정. 그 자리에서 편집 창을 연다. */
  const [openTaskId, setOpenTaskId] = useState<number | null>(null)
  const [openEventId, setOpenEventId] = useState<number | null>(null)
  const openTask = work.tasks.find((task) => task.id === openTaskId) ?? null
  const openEvent = work.events.find((event) => event.id === openEventId) ?? null
  const [isSearchOpen, setIsSearchOpen] = useState(false)
  const rec = useSyncExternalStore(subscribeRec, getRecState)
  const isRecording = rec.phase !== 'idle'

  // 녹음을 시작하지 못했거나 도중에 끊겼으면 알린다.
  useEffect(() => {
    if (!rec.error) return
    toast.error(rec.error)
    clearRecError()
  }, [rec.error])

  // 서버가 뒤에서 한 일을 알린다. (회의가 끝난 뒤의 할 일 등록 등)
  useEffect(() => subscribe<{ message: string }>('notice', (notice) => toast(notice.message)), [])

  // 녹음 중에 창을 닫거나 새로 고치면 녹음이 끊기므로 브라우저가 한 번 물어보게 한다.
  useEffect(() => {
    if (!isRecording) return
    const handleBeforeUnload = (event: BeforeUnloadEvent) => event.preventDefault()
    window.addEventListener('beforeunload', handleBeforeUnload)
    return () => window.removeEventListener('beforeunload', handleBeforeUnload)
  }, [isRecording])
  const [isSettingsOpen, setIsSettingsOpen] = useState(false)
  const status = useServerStatus()
  const current = MENU.find((item) => isCurrent(item.path, pathname))
  const layout = useMemo<LayoutContext>(() => ({ openSearch: () => setIsSearchOpen(true) }), [])

  const handleOpenResult = (result: SearchResult) => {
    const path = resultPath(result)
    if (path) void navigate(path)
    else if (result.kind === 'task') setOpenTaskId(result.id)
    else setOpenEventId(result.id)
  }

  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setIsSearchOpen((open) => !open)
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [])

  return (
    <SidebarProvider>
      <Sidebar collapsible="icon">
        <SidebarHeader>
          <div className="flex h-8 items-center gap-2 px-2 group-data-[collapsible=icon]:justify-center group-data-[collapsible=icon]:px-0">
            <span className="flex size-6 shrink-0 items-center justify-center rounded-sm bg-primary text-xs font-semibold text-primary-foreground">
              1
            </span>
            <span className="font-semibold text-sidebar-accent-foreground group-data-[collapsible=icon]:hidden">
              OneByOne
            </span>
          </div>
        </SidebarHeader>
        <SidebarContent>
          <SidebarGroup>
            <SidebarGroupContent>
              <SidebarMenu>
                <SidebarMenuItem>
                  <SidebarMenuButton tooltip="검색 (Ctrl+K)" onClick={() => setIsSearchOpen(true)}>
                    <Search />
                    <span>검색</span>
                    <kbd className="ml-auto font-mono text-xs text-subtle-foreground">Ctrl K</kbd>
                  </SidebarMenuButton>
                </SidebarMenuItem>
                {isRecording && rec.meetingId !== null && (
                  <SidebarMenuItem>
                    <SidebarMenuButton
                      tooltip="녹음 중인 회의로 가기"
                      className="text-destructive hover:text-destructive"
                      onClick={() => void navigate(`/meetings/${rec.meetingId}`)}
                    >
                      <span className={`rec-dot mx-1 ${rec.phase === 'recording' ? 'live' : ''}`} />
                      <span className="tabular-nums" data-nav-rec>
                        녹음 중 {formatClock(rec.elapsedMs)}
                      </span>
                    </SidebarMenuButton>
                  </SidebarMenuItem>
                )}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>
          <SidebarGroup>
            <SidebarGroupContent>
              <nav aria-label="주 메뉴">
                <SidebarMenu>
                  {MENU.map((item) => (
                    <SidebarMenuItem key={item.path}>
                      <SidebarMenuButton asChild tooltip={item.label} isActive={isCurrent(item.path, pathname)}>
                        <NavLink to={item.path} end={item.path === '/'}>
                          <item.icon />
                          <span>{item.label}</span>
                        </NavLink>
                      </SidebarMenuButton>
                    </SidebarMenuItem>
                  ))}
                </SidebarMenu>
              </nav>
            </SidebarGroupContent>
          </SidebarGroup>
        </SidebarContent>
        <SidebarFooter>
          <SidebarMenu>
            <SidebarMenuItem>
              <SidebarMenuButton tooltip="설정" onClick={() => setIsSettingsOpen(true)}>
                <Settings />
                <span>설정</span>
              </SidebarMenuButton>
            </SidebarMenuItem>
          </SidebarMenu>
          <div
            role="status"
            className="flex h-8 items-center gap-2 px-2 text-xs text-muted-foreground group-data-[collapsible=icon]:justify-center group-data-[collapsible=icon]:px-0"
          >
            <span className={`size-2 shrink-0 rounded-full ${STATUS_DOT[status]}`} />
            <span className="group-data-[collapsible=icon]:sr-only">{STATUS_TEXT[status]}</span>
          </div>
        </SidebarFooter>
      </Sidebar>
      {/* 높이를 창에 맞춰 고정한다. 그래야 달력·칸반처럼 화면을 꽉 채우는 화면이 넘치지 않고, 긴 화면은 안쪽에서 스크롤된다. */}
      <SidebarInset className="h-svh min-h-0">
        <header className="flex h-12 shrink-0 items-center gap-2 border-b px-3">
          <SidebarTrigger aria-label="메뉴 접기/펴기" />
          <span className="font-medium">{current?.label ?? 'OneByOne'}</span>
          <div className="ml-auto">
            <ThemeToggle />
          </div>
        </header>
        <div className="min-h-0 flex-1 overflow-auto">
          <Outlet context={layout} />
        </div>
      </SidebarInset>
      <SearchPalette open={isSearchOpen} onOpenChange={setIsSearchOpen} onOpen={handleOpenResult} />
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
      <SettingsDialog open={isSettingsOpen} onClose={() => setIsSettingsOpen(false)} />
      <AlertPanel />
    </SidebarProvider>
  )
}
