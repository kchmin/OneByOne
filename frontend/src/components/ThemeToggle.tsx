import { Moon, Sun } from 'lucide-react'
import { useTheme } from '@/app/theme'
import { Button } from '@/components/ui/button'

/** 밝은 화면과 어두운 화면을 바꾼다. 고른 값은 브라우저에 저장된다. */
export function ThemeToggle() {
  const { theme, setTheme } = useTheme()
  const isDark = theme === 'dark'

  return (
    <Button
      variant="ghost"
      size="icon"
      aria-label={isDark ? '밝은 화면으로 바꾸기' : '어두운 화면으로 바꾸기'}
      onClick={() => setTheme(isDark ? 'light' : 'dark')}
    >
      {isDark ? <Sun /> : <Moon />}
    </Button>
  )
}
