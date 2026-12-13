import { Download, Paperclip, Plus } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { api, errorMessage } from '@/api'
import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { sizeLabel } from '@/lib/fileSize'
import type { Attachment, AttachmentOwner } from '@/shared/types'

type Props = {
  kind: AttachmentOwner
  ownerId: number
}

/**
 * 할 일이나 회의에 붙인 파일 목록. 파일을 붙이면 서버에 올려 보관한다.
 * 기존 앱은 PC의 파일을 골라 프로그램 폴더에 복사했고 "폴더" 단추로 그 폴더를 열었다.
 * 웹에서는 폴더를 열 수 없어서 그 자리에 "내려받기"를 둔다.
 */
export function Attachments({ kind, ownerId }: Props) {
  const [files, setFiles] = useState<Attachment[]>([])
  const [error, setError] = useState('')
  const [isUploading, setIsUploading] = useState(false)
  const [deleting, setDeleting] = useState<Attachment | null>(null)
  const picker = useRef<HTMLInputElement>(null)

  useEffect(() => {
    let ignore = false
    api
      .listAttachments(kind, ownerId)
      .then((list) => !ignore && setFiles(list))
      .catch((cause: unknown) => !ignore && setError(errorMessage(cause)))
    return () => {
      ignore = true
    }
  }, [kind, ownerId])

  const handlePick = async (picked: File[]) => {
    if (picked.length === 0) return
    setIsUploading(true)
    try {
      setFiles(await api.addAttachments(kind, ownerId, picked))
      setError('')
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setIsUploading(false)
    }
  }

  const handleDelete = async (file: Attachment) => {
    try {
      await api.deleteAttachment(file.id)
      setFiles((list) => list.filter((item) => item.id !== file.id))
      setError('')
    } catch (cause) {
      setError(errorMessage(cause))
    }
  }

  return (
    <div className="flex flex-col items-start gap-1.5">
      {files.length > 0 && (
        <ul className="flex w-full flex-col gap-1">
          {files.map((file) => (
            <li key={file.id} className="flex items-center gap-2 rounded-md border bg-card px-2.5 py-1.5">
              <Paperclip className="size-3.5 shrink-0 text-muted-foreground" aria-hidden />
              <a
                href={api.attachmentUrl(file.id, true)}
                target="_blank"
                rel="noreferrer"
                title={`열기: ${file.name}`}
                className="min-w-0 truncate underline-offset-4 hover:text-primary hover:underline"
              >
                {file.name}
              </a>
              <span className="shrink-0 text-xs text-muted-foreground">{sizeLabel(file.size)}</span>
              <Button asChild variant="ghost" size="xs" className="ml-auto shrink-0">
                <a href={api.attachmentUrl(file.id)} download={file.name} aria-label={`${file.name} 내려받기`}>
                  <Download />
                  내려받기
                </a>
              </Button>
              <Button
                variant="ghost"
                size="xs"
                className="shrink-0 text-destructive hover:text-destructive"
                aria-label={`${file.name} 삭제`}
                onClick={() => setDeleting(file)}
              >
                삭제
              </Button>
            </li>
          ))}
        </ul>
      )}
      <input
        ref={picker}
        type="file"
        multiple
        hidden
        aria-label="붙일 파일"
        onChange={(e) => {
          const picked = Array.from(e.target.files ?? [])
          // 같은 파일을 다시 골라도 반응하도록 비운다.
          e.target.value = ''
          void handlePick(picked)
        }}
      />
      <Button variant="secondary" size="sm" disabled={isUploading} onClick={() => picker.current?.click()}>
        <Plus />
        {isUploading ? '올리는 중…' : '파일 붙이기'}
      </Button>
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      <ConfirmDialog
        open={deleting !== null}
        title={`"${deleting?.name ?? ''}" 첨부를 삭제할까요?`}
        description="서버에 올린 파일이 지워집니다. 내 PC의 원본 파일은 지워지지 않습니다."
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => {
          if (deleting) void handleDelete(deleting)
          setDeleting(null)
        }}
        onCancel={() => setDeleting(null)}
      />
    </div>
  )
}
