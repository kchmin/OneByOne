import type { ReactNode } from 'react'
import { createBrowserRouter, RouterProvider } from 'react-router'
import { AppLayout } from '@/app/AppLayout'
import { MENU } from '@/app/menu'
import { ThemeProvider } from '@/app/theme'
import { Toaster } from '@/components/ui/sonner'
import { TooltipProvider } from '@/components/ui/tooltip'
import { CalendarPage } from '@/pages/CalendarPage'
import { DesignPage } from '@/pages/DesignPage'
import { HomePage } from '@/pages/HomePage'
import { KanbanPage } from '@/pages/KanbanPage'
import { MailPage } from '@/pages/MailPage'
import { MeetingsPage } from '@/pages/MeetingsPage'
import { MemoPage } from '@/pages/MemoPage'
import { ScrumPage } from '@/pages/ScrumPage'
import { PlaceholderPage } from '@/pages/PlaceholderPage'
import { RagPage } from '@/pages/RagPage'
import { ReportPage } from '@/pages/ReportPage'
import { TodoPage } from '@/pages/TodoPage'
import { WorkProvider } from '@/work/WorkProvider'

/** 만든 화면. 여기에 없는 메뉴는 "아직 만들지 않은 화면"으로 보인다. */
const PAGES: Record<string, ReactNode> = {
  '/todo': <TodoPage />,
  '/': <HomePage />,
  '/kanban': <KanbanPage />,
  '/memo': <MemoPage />,
  '/scrum': <ScrumPage />,
  '/meetings': <MeetingsPage />,
  '/calendar': <CalendarPage />,
  '/mail': <MailPage />,
  '/report': <ReportPage />,
  '/rag': <RagPage />
}

const router = createBrowserRouter([
  {
    element: <AppLayout />,
    children: [
      // 화면을 만들면 그 메뉴의 PlaceholderPage를 실제 화면으로 바꾼다.
      ...MENU.map((item) => ({ path: item.path, element: PAGES[item.path] ?? <PlaceholderPage item={item} /> })),
      // 회의 하나를 여는 주소
      { path: '/meetings/:id', element: <MeetingsPage /> },
      { path: '/design', element: <DesignPage /> },
      { path: '*', element: <p className="p-6 text-muted-foreground">없는 화면입니다.</p> }
    ]
  }
])

export default function App() {
  return (
    <ThemeProvider>
      <TooltipProvider>
        <WorkProvider>
          <RouterProvider router={router} />
        </WorkProvider>
        <Toaster />
      </TooltipProvider>
    </ThemeProvider>
  )
}
