import { useState } from 'react'
import { toast } from 'sonner'
import { ThemeToggle } from '@/components/ThemeToggle'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Calendar } from '@/components/ui/calendar'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'

const SWATCHES = [
  ['bg-background', '바탕'],
  ['bg-card', '카드'],
  ['bg-surface-2', '면 2'],
  ['bg-surface-3', '면 3'],
  ['bg-primary', '강조'],
  ['bg-success', '성공'],
  ['bg-warning', '주의'],
  ['bg-destructive', '위험']
] as const

/** 디자인 값이 제대로 적용됐는지 눈으로 확인하는 화면 (/design) */
export function DesignPage() {
  const [date, setDate] = useState<Date | undefined>(() => new Date())

  return (
    <main className="mx-auto flex max-w-4xl flex-col gap-8 p-6">
      <header className="flex items-center justify-between">
        <div>
          <h1>디자인 확인</h1>
          <p className="text-muted-foreground">DESIGN.md의 값이 적용된 모습</p>
        </div>
        <ThemeToggle />
      </header>

      <section className="flex flex-col gap-3">
        <h2>글자</h2>
        <div className="flex flex-col gap-2 rounded-lg border bg-card p-6">
          <h1>제목 1 · 오늘 할 일</h1>
          <h2>제목 2 · 이번 주 회의</h2>
          <h3>제목 3 · 스프린트 목표</h3>
          <p>본문 · 회의록의 할 일을 할 일 목록에 등록합니다. The quick brown fox 0123456789</p>
          <p className="text-muted-foreground">보조 글자 · 2026-12-13 오후 2:00</p>
          <p className="text-xs text-subtle-foreground">작은 글자 · 마지막 수정 3분 전</p>
          <code className="font-mono text-[13px]">mono · TASK-128</code>
        </div>
      </section>

      <section className="flex flex-col gap-3">
        <h2>색</h2>
        <div className="grid grid-cols-4 gap-3">
          {SWATCHES.map(([className, name]) => (
            <div key={className} className="flex flex-col gap-1">
              <div className={`h-12 rounded-md border ${className}`} />
              <span className="text-xs text-muted-foreground">{name}</span>
            </div>
          ))}
        </div>
      </section>

      <section className="flex flex-col gap-3">
        <h2>버튼과 표시</h2>
        <div className="flex flex-wrap items-center gap-2 rounded-lg border bg-card p-6">
          <Button onClick={() => toast('저장했습니다.')}>저장</Button>
          <Button variant="secondary">취소</Button>
          <Button variant="outline">내보내기</Button>
          <Button variant="ghost">더 보기</Button>
          <Button variant="destructive">삭제</Button>
          <Button disabled>사용 불가</Button>
          <Badge>중요</Badge>
          <Badge variant="secondary">하는 중</Badge>
          <Badge variant="outline">백로그</Badge>
        </div>
      </section>

      <section className="flex flex-col gap-3">
        <h2>입력</h2>
        <div className="grid gap-4 rounded-lg border bg-card p-6 sm:grid-cols-2">
          <div className="flex flex-col gap-3">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="title">제목</Label>
              <Input id="title" placeholder="할 일을 입력하세요" />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="notes">메모</Label>
              <Textarea id="notes" placeholder="자세한 내용" />
            </div>
            <div className="flex items-center gap-2">
              <Checkbox id="done" defaultChecked />
              <Label htmlFor="done">끝난 할 일 보기</Label>
            </div>
            <Dialog>
              <DialogTrigger asChild>
                <Button variant="outline" className="self-start">대화 상자 열기</Button>
              </DialogTrigger>
              <DialogContent>
                <DialogHeader>
                  <DialogTitle>할 일을 삭제할까요?</DialogTitle>
                  <DialogDescription>삭제한 할 일은 되돌릴 수 없습니다.</DialogDescription>
                </DialogHeader>
                <DialogFooter>
                  <Button variant="secondary">취소</Button>
                  <Button variant="destructive">삭제</Button>
                </DialogFooter>
              </DialogContent>
            </Dialog>
          </div>
          <Calendar mode="single" selected={date} onSelect={setDate} className="rounded-md border" />
        </div>
      </section>
    </main>
  )
}
