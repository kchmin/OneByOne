import { Palette } from 'lucide-react'
import { useNavigate } from 'react-router'
import {
  Command,
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList
} from '@/components/ui/command'
import { MENU } from './menu'

type Props = {
  open: boolean
  onOpenChange: (open: boolean) => void
}

/**
 * Ctrl+K로 여는 검색창. 지금은 화면 이동만 된다.
 * 회의·할 일·일정·메모를 찾는 전체 검색은 #20에서 여기에 더한다.
 */
export function SearchPalette({ open, onOpenChange }: Props) {
  const navigate = useNavigate()

  const go = (path: string) => {
    onOpenChange(false)
    void navigate(path)
  }

  return (
    <CommandDialog open={open} onOpenChange={onOpenChange} title="검색" description="화면 이름을 입력해 이동합니다.">
      <Command>
        <CommandInput placeholder="화면 이름으로 이동…" />
        <CommandList>
          <CommandEmpty>찾는 화면이 없습니다.</CommandEmpty>
          <CommandGroup heading="화면">
            {MENU.map((item) => (
              <CommandItem key={item.path} value={item.label} onSelect={() => go(item.path)}>
                <item.icon />
                {item.label}
              </CommandItem>
            ))}
            <CommandItem value="디자인 확인" onSelect={() => go('/design')}>
              <Palette />
              디자인 확인
            </CommandItem>
          </CommandGroup>
        </CommandList>
      </Command>
    </CommandDialog>
  )
}
