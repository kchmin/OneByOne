import { useLlmStatus } from './useLlmStatus'

/** 화면 머리줄에 두는 글쓰기 모델 상태 한 줄. 연결되지 않았으면 이유를 알린다. */
export function LlmStatusNote() {
  const llm = useLlmStatus()
  if (!llm) return null
  return llm.ok ? (
    <span className="text-muted-foreground">{llm.provider === 'claude' ? 'Claude 사용 중' : '로컬 모델 사용 중'}</span>
  ) : (
    <span role="alert" className="text-warning">
      {llm.error ?? '글쓰기 모델에 연결되지 않았습니다'} 설정에서 확인하세요.
    </span>
  )
}
