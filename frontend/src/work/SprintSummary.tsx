import type { SprintProgress } from './scrum'

/** 스프린트의 진행률 막대와 "완료 n점 / 전체 n점" */
export function ProgressBar({ progress }: { progress: SprintProgress }) {
  return (
    <div
      className="h-2.5 overflow-hidden rounded-full bg-secondary"
      role="progressbar"
      aria-label="스프린트 진행률"
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={progress.percent}
    >
      <div
        className="h-full bg-success transition-[width]"
        style={{ width: `${progress.total ? (progress.burned / progress.total) * 100 : 0}%` }}
      />
    </div>
  )
}
