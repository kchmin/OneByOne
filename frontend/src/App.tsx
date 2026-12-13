import { ThemeProvider } from 'next-themes'
import { createBrowserRouter, RouterProvider } from 'react-router'
import { Toaster } from '@/components/ui/sonner'
import { TooltipProvider } from '@/components/ui/tooltip'
import { DesignPage } from '@/pages/DesignPage'
import { StatusPage } from '@/pages/StatusPage'

const router = createBrowserRouter([
  { path: '/', element: <StatusPage /> },
  { path: '/design', element: <DesignPage /> },
  { path: '*', element: <p className="p-6">없는 화면입니다.</p> }
])

export default function App() {
  return (
    <ThemeProvider attribute="class" defaultTheme="dark" enableSystem={false} storageKey="onebyone-theme">
      <TooltipProvider>
        <RouterProvider router={router} />
        <Toaster />
      </TooltipProvider>
    </ThemeProvider>
  )
}
