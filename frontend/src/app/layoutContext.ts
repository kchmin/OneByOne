import { useOutletContext } from 'react-router'

/** 화면 틀이 안쪽 화면에 내어 주는 것 */
export interface LayoutContext {
  /** 전체 검색 창을 연다 (Ctrl+K와 같다). */
  openSearch: () => void
}

export const useLayout = () => useOutletContext<LayoutContext>()
