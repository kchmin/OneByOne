import { createBrowserRouter, RouterProvider } from 'react-router'
import { StatusPage } from '@/pages/StatusPage'

const router = createBrowserRouter([
  { path: '/', element: <StatusPage /> },
  { path: '*', element: <p>없는 화면입니다.</p> }
])

export default function App() {
  return <RouterProvider router={router} />
}
