import type {
  AppConfig,
  Attachment,
  AttachmentOwner,
  CalendarEvent,
  EventPatch,
  ImportState,
  MailRequest,
  Meeting,
  MeetingJobState,
  MeetingPatch,
  MeetingSummary,
  Memo,
  MemoPatch,
  MinutesState,
  RagAddResult,
  RagDoc,
  RagDocPatch,
  RagMessage,
  ScrumLog,
  ScrumLogPatch,
  SearchResult,
  Sprint,
  SprintPatch,
  SystemStatus,
  Task,
  TaskAlert,
  TaskPatch
} from '@/shared/types'
import { http } from './http'

export { ApiError, errorMessage } from './http'

export interface Health {
  status: string
  time: string
}

/**
 * 서버 API. 기존 앱의 window.api(shared/types.ts의 Api)를 대신한다.
 * 기능을 옮길 때마다 같은 이름의 함수를 여기에 더한다.
 */
export const api = {
  health: () => http.get<Health>('/health'),

  status: () => http.get<SystemStatus>('/status'),
  getConfig: () => http.get<AppConfig>('/config'),
  /** 설정을 저장하고, 바뀐 설정으로 본 시스템 상태를 돌려준다. */
  setConfig: (config: AppConfig) => http.put<SystemStatus>('/config', config),
  /** 지금 설정으로 글쓰기 모델을 짧게 한 번 불러 보고, 모델의 답을 돌려준다. */
  testAi: () => http.post<{ text: string }>('/ai/test', {}).then((answer) => answer.text),

  listTasks: () => http.get<Task[]>('/tasks'),
  createTask: (patch: TaskPatch) => http.post<Task>('/tasks', patch),
  /** 보낸 항목만 바뀐다. null로 보낸 항목은 비워진다. */
  updateTask: (id: number, patch: TaskPatch) => http.patch<Task>(`/tasks/${id}`, patch),
  deleteTask: (id: number) => http.delete(`/tasks/${id}`),

  // 주소가 /events가 아닌 것은 그 주소를 실시간 이벤트 연결이 쓰고 있어서다.
  listEvents: () => http.get<CalendarEvent[]>('/calendar-events'),
  createEvent: (patch: EventPatch) => http.post<CalendarEvent>('/calendar-events', patch),
  updateEvent: (id: number, patch: EventPatch) => http.patch<CalendarEvent>(`/calendar-events/${id}`, patch),
  deleteEvent: (id: number) => http.delete(`/calendar-events/${id}`),

  listAttachments: (kind: AttachmentOwner, id: number) => http.get<Attachment[]>(`/attachments?kind=${kind}&id=${id}`),
  /** 파일을 올려 붙인다. 붙인 뒤의 전체 목록을 돌려준다. */
  addAttachments: (kind: AttachmentOwner, id: number, files: File[]) => {
    const form = new FormData()
    files.forEach((file) => form.append('files', file))
    return http.post<Attachment[]>(`/attachments?kind=${kind}&id=${id}`, form)
  },
  deleteAttachment: (id: number) => http.delete(`/attachments/${id}`),
  listSprints: () => http.get<Sprint[]>('/sprints'),
  createSprint: (patch: SprintPatch) => http.post<Sprint>('/sprints', patch),
  updateSprint: (id: number, patch: SprintPatch) => http.patch<Sprint>(`/sprints/${id}`, patch),
  deleteSprint: (id: number) => http.delete(`/sprints/${id}`),
  /** 스프린트를 종료한다. 끝내지 못해 백로그로 돌아간 할 일의 수를 돌려준다. */
  completeSprint: (id: number) => http.post<{ moved: number }>(`/sprints/${id}/complete`).then((result) => result.moved),

  /** 데일리 스크럼 기록 (최근 날짜부터) */
  listScrumLogs: () => http.get<ScrumLog[]>('/scrum-logs'),
  /** 그 날짜의 기록을 저장한다. 이미 있으면 덮어쓴다. */
  saveScrumLog: (patch: ScrumLogPatch) => http.put<ScrumLog>('/scrum-logs', patch),
  deleteScrumLog: (id: number) => http.delete(`/scrum-logs/${id}`),

  /** 회의, 할 일, 일정, 메모, 데일리 스크럼을 한 번에 찾는다. */
  search: (query: string) => http.get<SearchResult[]>(`/search?q=${encodeURIComponent(query)}`),

  /** 회의 목록 (최근 회의부터). query: 찾을 말 (제목, 장소, 참석자, 회의록, 발언) */
  listMeetings: (query = '') => http.get<MeetingSummary[]>(query.trim() ? `/meetings?q=${encodeURIComponent(query)}` : '/meetings'),
  getMeeting: (id: number) => http.get<Meeting>(`/meetings/${id}`),
  createMeeting: (patch: MeetingPatch) => http.post<Meeting>('/meetings', patch),
  updateMeeting: (id: number, patch: MeetingPatch) => http.patch<Meeting>(`/meetings/${id}`, patch),
  deleteMeeting: (id: number) => http.delete(`/meetings/${id}`),
  /** 녹음을 시작한다. 한 번에 한 회의만 녹음할 수 있다. */
  recStart: (id: number) => http.post<void>(`/meetings/${id}/recording/start`),
  /** 녹음한 소리 조각(webm)을 보낸다. 빈 조각은 "아직 녹음 중"이라는 신호다. */
  recAudioChunk: (id: number, chunk: Uint8Array) =>
    http.post<void>(`/meetings/${id}/recording/audio`, chunk.length ? chunk : undefined),
  /** 말 구간 하나(16kHz 한 채널 16비트 PCM)를 보낸다. 받아 적은 문장은 segment 이벤트로 온다. */
  recSpeech: (id: number, startMs: number, endMs: number, pcm16: Uint8Array) =>
    http.post<void>(`/meetings/${id}/recording/speech?startMs=${Math.round(startMs)}&endMs=${Math.round(endMs)}`, pcm16),
  /** 녹음을 끝낸다. finalAudio는 재생 길이 정보를 바로잡은 녹음 파일 전체 */
  recStop: (id: number, finalAudio: Uint8Array | null, durationMs: number) =>
    http.post<Meeting>(`/meetings/${id}/recording/stop?durationMs=${Math.round(durationMs)}`, finalAudio ?? undefined),
  /**
   * 녹음(또는 영상) 파일 하나를 올려 회의로 등록한다. 받아 적기는 서버가 차례로 하고 import 이벤트로 진행 상황을 알린다.
   * 파일의 수정 시각을 녹음이 끝난 시각으로 본다.
   */
  importAudio: (file: File) =>
    http.post<{ id: number }>(
      `/meetings/import?name=${encodeURIComponent(file.name)}&lastModified=${file.lastModified}`,
      file
    ),
  getImportState: (id: number) => http.get<ImportState | null>(`/meetings/${id}/import`),
  /** 발언 기록 전체로 회의록을 처음부터 다시 만든다. 쓰는 중인 글은 minutes 이벤트로 온다. */
  regenerateMinutes: (id: number) => http.post<void>(`/meetings/${id}/minutes/regenerate`),
  getMinutesState: (id: number) => http.get<MinutesState | null>(`/meetings/${id}/minutes`),
  /** 회의 정보, 회의록, 발언 기록을 담은 Markdown 파일의 주소 (내려받기) */
  minutesExportUrl: (id: number) => `/api/meetings/${id}/minutes/export`,
  /** 회의록의 "할 일" 항목을 할 일로 등록한다. 새로 등록된 개수를 돌려준다. */
  importMeetingTasks: (meetingId: number) =>
    http.post<{ added: number }>(`/meetings/${meetingId}/tasks/import`).then((result) => result.added),
  /** 녹음에서 발언자를 구분한다. count를 주면 그 인원수로 나눈다. 진행 상태는 meetingJob 이벤트로 온다. */
  diarize: (meetingId: number, count?: number) =>
    http.post<void>(`/meetings/${meetingId}/diarize${count ? `?count=${count}` : ''}`),
  /** 발언자 번호에 이름을 붙인다. 빈 이름이면 이름을 지운다. */
  renameSpeaker: (meetingId: number, speaker: number, name: string) =>
    http.put<Meeting>(`/meetings/${meetingId}/speakers/${speaker}`, { name }),
  /** 지금 회의록으로 회의 결과 메일 초안을 쓴다. 쓰는 중인 글은 meetingJob 이벤트로 온다. */
  writeFollowupMail: (meetingId: number) => http.post<void>(`/meetings/${meetingId}/mail`),
  /** 고친 메일 초안을 저장한다. */
  saveFollowupMail: (meetingId: number, text: string) => http.put<Meeting>(`/meetings/${meetingId}/mail`, { text }),
  /** 이 회의에서 돌고 있거나 돌았던 작업(발언자 구분, 메일 초안)의 상태 */
  getMeetingJobs: (meetingId: number) => http.get<MeetingJobState[]>(`/meetings/${meetingId}/jobs`),
  /**
   * 메일 초안을 고른 말투로 다시 쓴다. 다 쓸 때까지 기다린다. 쓰는 중인 글은 mailProgress 이벤트로 온다.
   * 도중에 멈췄으면 cancelled가 true이고 text는 null이다.
   */
  rewriteMail: (request: MailRequest) => http.post<{ text: string | null; cancelled: boolean }>('/mail/rewrite', request),
  /** 쓰고 있는 메일 다듬기를 멈춘다. */
  cancelMail: () => http.post<void>('/mail/cancel'),
  /** 기간(from ~ to) 동안의 업무를 모은 보고서 초안 (마크다운) */
  buildReport: (from: string, to: string, title: string) =>
    http
      .get<{ text: string }>(`/report?from=${from}&to=${to}&title=${encodeURIComponent(title)}`)
      .then((report) => report.text),
  /** 초안을 보고서 문체로 다듬는다. 다 쓸 때까지 기다린다. 쓰는 중인 글은 reportProgress 이벤트로 온다. */
  polishReport: (draft: string) => http.post<{ text: string }>('/report/polish', { draft }).then((report) => report.text),
  /** 문서 Q&A에 등록한 문서 (최근 것부터) */
  ragDocs: () => http.get<RagDoc[]>('/rag/docs'),
  /** 파일을 올려 같은 분류로 등록한다. 읽지 못한 파일은 이유와 함께 돌려준다. */
  ragAddFiles: (files: File[], category: string) => {
    const form = new FormData()
    files.forEach((file) => form.append('files', file))
    form.append('category', category)
    return http.post<RagAddResult>('/rag/docs/files', form)
  },
  ragAddText: (title: string, text: string, category: string) => http.post<RagDoc>('/rag/docs/text', { title, text, category }),
  ragUpdateDoc: (id: number, patch: RagDocPatch) => http.patch<RagDoc>(`/rag/docs/${id}`, patch),
  ragDeleteDoc: (id: number) => http.delete(`/rag/docs/${id}`),
  /** 따로 등록하지 않아도 검색되는 회의록과 메모의 수 */
  ragBuiltins: () => http.get<{ meetings: number; memos: number }>('/rag/builtins'),
  /** 분류의 대화 기록 */
  ragMessages: (category: string) => http.get<RagMessage[]>(`/rag/messages?category=${encodeURIComponent(category)}`),
  ragClear: (category: string) => http.delete(`/rag/messages?category=${encodeURIComponent(category)}`),
  /** 그 분류의 문서만 검색해 답한다. 다 쓸 때까지 기다린다. 쓰는 중인 답은 ragProgress 이벤트로 온다. */
  ragAsk: (category: string, question: string) =>
    http.post<{ messages: RagMessage[]; cancelled: boolean }>('/rag/ask', { category, question }),
  ragCancel: () => http.post<void>('/rag/cancel'),
  /** 참석자로 쓴 적이 있는 이름 */
  listPeople: () => http.get<string[]>('/people'),
  /** 녹음 파일의 주소 (<audio>에 넣는다) */
  meetingAudioUrl: (id: number) => `/api/meetings/${id}/audio`,

  listMemos: () => http.get<Memo[]>('/memos'),
  /** columns: 메모판 한 줄에 들어가는 메모지 수 (빈자리를 찾는 데 쓴다) */
  createMemo: (patch: MemoPatch, columns: number) => http.post<Memo>(`/memos?columns=${columns}`, patch),
  updateMemo: (id: number, patch: MemoPatch) => http.patch<Memo>(`/memos/${id}`, patch),
  deleteMemo: (id: number) => http.delete(`/memos/${id}`),
  /** 메모지를 할 일로 등록하고 둘을 연결한다. */
  memoToTask: (memoId: number) => http.post<Memo>(`/memos/${memoId}/to-task`),
  /** 할 일을 메모지로 붙이고 둘을 연결한다. */
  taskToMemo: (taskId: number, columns: number) => http.post<Memo>(`/memos/from-task/${taskId}?columns=${columns}`),
  /** 메모지를 줄 맞춰 다시 놓는다. boardWidth: 메모판의 폭(픽셀) */
  tidyMemos: (boardWidth: number) => http.post<Memo[]>(`/memos/tidy?boardWidth=${Math.round(boardWidth)}`),

  /** 지금 떠 있는 할 일 알림 */
  listAlerts: () => http.get<TaskAlert[]>('/alerts'),
  /** 알림을 확인하고 닫는다. id를 주지 않으면 모두 닫는다. */
  dismissAlert: (id?: number) => http.post<void>(id === undefined ? '/alerts/dismiss' : `/alerts/${id}/dismiss`),
  /** 몇 분 뒤에 다시 알린다. */
  snoozeAlert: (id: number, minutes: number) => http.post<void>(`/alerts/${id}/snooze`, { minutes }),
  completeAlert: (id: number) => http.post<void>(`/alerts/${id}/complete`),

  /** 첨부 파일의 주소. open이면 브라우저에서 열 수 있는 형식은 바로 보여 주고, 아니면 내려받는다. */
  attachmentUrl: (id: number, open = false) => `/api/attachments/${id}/file${open ? '?open=true' : ''}`
}
