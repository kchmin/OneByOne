import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'

type Props = {
  open: boolean
  title: string
  description?: string
  confirmLabel?: string
  /** 삭제처럼 되돌릴 수 없는 일이면 true. 확인 버튼이 위험 색으로 보인다. */
  isDestructive?: boolean
  onConfirm: () => void
  onCancel: () => void
}

/** "정말 할까요?"를 묻는 공통 대화 상자 */
export function ConfirmDialog({
  open,
  title,
  description,
  confirmLabel = '확인',
  isDestructive = false,
  onConfirm,
  onCancel
}: Props) {
  return (
    <Dialog open={open} onOpenChange={(next) => !next && onCancel()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          {description && <DialogDescription>{description}</DialogDescription>}
        </DialogHeader>
        <DialogFooter>
          <Button variant="secondary" onClick={onCancel}>
            취소
          </Button>
          <Button variant={isDestructive ? 'destructive' : 'default'} onClick={onConfirm}>
            {confirmLabel}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
