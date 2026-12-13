import { shortDate, today } from '@/lib/dates'
import type { Sprint, Task } from '@/shared/types'
import { burndownOf } from './scrum'

const W = 300
const H = 170
const PAD = { left: 30, right: 10, top: 10, bottom: 22 }

/** 남은 포인트가 날마다 어떻게 줄었는지 보여 주는 번다운 차트. 기존 앱의 그림을 그대로 옮겼다. */
export function Burndown({ sprint, tasks }: { sprint: Sprint; tasks: Task[] }) {
  const { days, total, actual } = burndownOf(sprint, tasks, today())
  const x = (i: number): number => PAD.left + (i / days.length) * (W - PAD.left - PAD.right)
  const y = (v: number): number => PAD.top + (1 - (total ? v / total : 0)) * (H - PAD.top - PAD.bottom)
  const line = actual.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ')
  const last = actual[actual.length - 1]

  return (
    <svg
      className="burndown"
      viewBox={`0 0 ${W} ${H}`}
      role="img"
      aria-label={`번다운 차트. 전체 ${total}점 가운데 ${last}점 남음`}
    >
      <line x1={PAD.left} y1={y(0)} x2={W - PAD.right} y2={y(0)} className="axis" />
      <line x1={PAD.left} y1={PAD.top} x2={PAD.left} y2={y(0)} className="axis" />
      <text x={PAD.left - 5} y={y(total) + 4} textAnchor="end" className="tick">
        {total}
      </text>
      {total > 0 && (
        <text x={PAD.left - 5} y={y(0) + 4} textAnchor="end" className="tick">
          0
        </text>
      )}
      <text x={PAD.left} y={H - 5} className="tick">
        {shortDate(sprint.startDate).split(' ')[0]}
      </text>
      <text x={W - PAD.right} y={H - 5} textAnchor="end" className="tick">
        {shortDate(sprint.endDate).split(' ')[0]}
      </text>
      {/* 계획대로라면 따라가야 할 선 */}
      <line x1={x(0)} y1={y(total)} x2={x(days.length)} y2={y(0)} className="ideal" />
      {total > 0 && <path d={line} className="actual" />}
      {total > 0 && actual.length > 1 && <circle cx={x(actual.length - 1)} cy={y(last)} r={3.5} className="actual-dot" />}
    </svg>
  )
}
