import { createBrowserRouter, RouterProvider } from 'react-router'
import { AppLayout } from '@/app/AppLayout'
import { MENU } from '@/app/menu'
import { ThemeProvider } from '@/app/theme'
import { Toaster } from '@/components/ui/sonner'
import { TooltipProvider } from '@/components/ui/tooltip'
import { DesignPage } from '@/pages/DesignPage'
import { PlaceholderPage } from '@/pages/PlaceholderPage'

const router = createBrowserRouter([
  {
    element: <AppLayout />,
    children: [
      // 화면을 만들면 그 메뉴의 PlaceholderPage를 실제 화면으로 바꾼다.
      ...MENU.map((item) => ({ path: item.path, element: <PlaceholderPage item={item} /> })),
      { path: '/design', element: <DesignPage /> },
      { path: '*', element: <p className="p-6 text-muted-foreground">없는 화면입니다.</p> }
    ]
  }
])

export default function App() {
  return (
    <ThemeProvider>
      <TooltipProvider>
        <RouterProvider router={router} />
        <Toaster />
      </TooltipProvider>
    </ThemeProvider>
  )
}
