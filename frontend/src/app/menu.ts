import {
  Bot,
  CalendarDays,
  ChartColumn,
  Columns3,
  Flag,
  House,
  LibraryBig,
  Mail,
  Mic,
  SquareCheck,
  StickyNote,
  type LucideIcon
} from 'lucide-react'

export interface MenuItem {
  /** 주소. 홈은 '/' */
  path: string
  label: string
  icon: LucideIcon
  /** 이 화면을 만드는 이슈 번호. 화면이 만들어지면 지운다. */
  issues?: number[]
}

/** 왼쪽 메뉴. 순서와 이름은 기존 앱과 같다. */
export const MENU: MenuItem[] = [
  { path: '/', label: '홈', icon: House, issues: [16] },
  { path: '/todo', label: '할 일', icon: SquareCheck, issues: [9, 10] },
  { path: '/kanban', label: '칸반', icon: Columns3, issues: [11] },
  { path: '/scrum', label: '스크럼', icon: Flag, issues: [18, 19] },
  { path: '/calendar', label: '달력', icon: CalendarDays, issues: [12, 13] },
  { path: '/meetings', label: '회의', icon: Mic, issues: [21] },
  { path: '/memo', label: '메모', icon: StickyNote, issues: [17] },
  { path: '/mail', label: '메일', icon: Mail, issues: [30] },
  { path: '/report', label: '보고서', icon: ChartColumn, issues: [31] },
  { path: '/orders', label: '작업 지시', icon: Bot, issues: [34, 35] },
  { path: '/rag', label: '문서 Q&A', icon: LibraryBig, issues: [32, 33] }
]
