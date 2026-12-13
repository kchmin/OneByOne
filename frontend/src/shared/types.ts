export type MeetingStatus = 'draft' | 'recording' | 'done'

export interface MeetingSummary {
  id: number
  title: string
  place: string
  location: string
  startedAt: string
  endedAt: string | null
  status: MeetingStatus
  hasAudio: boolean
  attendeeCount: number
}

export interface Segment {
  id: number
  meetingId: number
  startMs: number
  endMs: number
  text: string
  /** 발언자 번호 (1부터). 아직 구분하지 않았으면 null */
  speaker: number | null
}

export interface Meeting extends MeetingSummary {
  attendees: string[]
  audioPath: string | null
  audioDurationMs: number | null
  minutes: string
  segments: Segment[]
  /** 발언자 번호에 붙인 이름. 이름을 정하지 않은 번호는 들어 있지 않다. */
  speakerNames: Record<number, string>
  /** 참석자에게 보낼 회의 결과 메일 초안 */
  followupMail: string
}

/** 발언자 구분이나 회의 결과 메일 작성처럼 회의가 끝난 뒤 뒤에서 도는 작업의 상태 */
export interface MeetingJobState {
  meetingId: number
  job: 'diarize' | 'mail'
  running: boolean
  /** 메일 초안처럼 쓰는 중인 글 */
  text?: string
  error?: string
}

export interface MeetingPatch {
  title?: string
  place?: string
  location?: string
  startedAt?: string
  endedAt?: string | null
  attendees?: string[]
  minutes?: string
}

export type TaskStatus = 'todo' | 'doing' | 'done'

/** 할 일. 할 일 목록, 칸반, 달력이 모두 이 데이터를 함께 쓴다. */
export interface Task {
  id: number
  title: string
  notes: string
  status: TaskStatus
  /** 0: 보통, 1: 중요 */
  priority: number
  /** 기간 시작일 (YYYY-MM-DD) */
  startDate: string | null
  /** 기간 종료일, 곧 기한 (YYYY-MM-DD) */
  dueDate: string | null
  /** 하루짜리 할 일을 할 시각 (HH:MM). 주간·일간 달력에서 그 시간대에 놓인다. */
  startTime: string | null
  endTime: string | null
  /** 알림을 띄울 시각. 이 시각이 되면 화면 맨 앞에 알림 창이 뜬다. */
  remindAt: string | null
  position: number
  assignee: string
  /** 회의록에서 만든 할 일이면 그 회의 */
  meetingId: number | null
  meetingTitle: string | null
  /** 이 할 일과 연결된 메모지 */
  memoId: number | null
  /** 들어 있는 스프린트. 없으면 백로그 */
  sprintId: number | null
  /** 일의 크기를 어림한 스토리 포인트. 입력하지 않으면 계산할 때 1로 본다. */
  points: number | null
  /** 프로젝트·고객사 등으로 걸러 보기 위한 꼬리표 */
  tags: string[]
  /** 하위 할 일 */
  checklist: ChecklistItem[]
  createdAt: string
  completedAt: string | null
}

/** 알림 시각이 되어 알림 창에 떠 있는 할 일 */
export interface TaskAlert {
  id: number
  title: string
  remindAt: string
  dueDate: string | null
  startTime: string | null
  priority: number
}

export interface ChecklistItem {
  text: string
  done: boolean
}

export type AttachmentOwner = 'task' | 'meeting'

/** 할 일이나 회의에 붙인 파일. 서버의 파일 경로(기존 앱의 path)는 화면으로 오지 않는다. */
export interface Attachment {
  id: number
  ownerKind: AttachmentOwner
  ownerId: number
  name: string
  size: number
  createdAt: string
}

export interface TaskPatch {
  title?: string
  notes?: string
  status?: TaskStatus
  priority?: number
  startDate?: string | null
  dueDate?: string | null
  startTime?: string | null
  endTime?: string | null
  remindAt?: string | null
  position?: number
  assignee?: string
  sprintId?: number | null
  points?: number | null
  tags?: string[]
  checklist?: ChecklistItem[]
}

export type SprintStatus = 'planned' | 'active' | 'done'

/** 스크럼의 스프린트: 정해진 기간 동안 끝낼 할 일의 묶음 */
export interface Sprint {
  id: number
  name: string
  goal: string
  /** YYYY-MM-DD */
  startDate: string
  endDate: string
  status: SprintStatus
}

export interface SprintPatch {
  name?: string
  goal?: string
  startDate?: string
  endDate?: string
  status?: SprintStatus
}

/** 데일리 스크럼 기록. 날짜마다 한 건 */
export interface ScrumLog {
  id: number
  date: string
  /** 어제 한 일 */
  yesterday: string
  /** 오늘 할 일 */
  today: string
  /** 막히는 점 */
  blockers: string
}

export interface ScrumLogPatch {
  date: string
  yesterday?: string
  today?: string
  blockers?: string
}

/** 달력에 직접 등록하는 일정 */
export interface CalendarEvent {
  id: number
  title: string
  notes: string
  location: string
  startsAt: string
  endsAt: string | null
  allDay: boolean
}

export interface EventPatch {
  title?: string
  notes?: string
  location?: string
  startsAt?: string
  endsAt?: string | null
  allDay?: boolean
}

export type MemoColor = 'yellow' | 'pink' | 'blue' | 'green' | 'purple'

export interface Memo {
  id: number
  content: string
  color: MemoColor
  pinned: boolean
  /** 메모판에서의 위치 (왼쪽 위 기준, 픽셀) */
  x: number
  y: number
  /** 메모지 크기 (픽셀) */
  w: number
  h: number
  /** 겹쳤을 때 위에 오는 순서 */
  z: number
  /** 연결된 할 일. 연결되면 메모지와 할 일의 내용이 서로 따라간다. */
  taskId: number | null
  taskStatus: TaskStatus | null
  updatedAt: string
}

export interface MemoPatch {
  content?: string
  color?: MemoColor
  pinned?: boolean
  x?: number
  y?: number
  w?: number
  h?: number
  /** 맨 앞으로 가져온다. */
  front?: boolean
}

/** 화면에 보여 주는 DB 접속 정보. 서버를 시작할 때 정해지며 화면에서 바꿀 수 없다. 비밀번호는 오지 않는다. */
export interface DbInfo {
  host: string
  port: number
  user: string
  database: string
}

/** mic: 마이크, system: PC에서 재생되는 소리(화상회의, 동영상 등), both: 둘을 섞어서 */
export type AudioSource = 'mic' | 'system' | 'both'

/**
 * 서버에 저장하는 설정.
 * 기존 앱의 설정에서 마이크와 녹음할 소리는 브라우저마다 달라 브라우저에 저장하고(#24),
 * 바탕화면 할 일은 웹에서의 방침이 정해지면 다룬다(#36).
 */
export interface AppConfig {
  db: DbInfo
  ollama: { url: string; model: string }
  /** 회의록·보고서·메일을 쓰는 모델 */
  ai: {
    /** ollama: 이 PC의 로컬 모델, claude: Anthropic의 Claude (인터넷과 API 키 필요) */
    provider: 'ollama' | 'claude'
    claudeModel: string
    /** 저장된 키는 화면으로 오지 않는다. 새 키를 넣을 때만 값을 넣어 보낸다. */
    claudeKey: string
    /** 저장된 키가 있는지 */
    hasClaudeKey?: boolean
  }
  stt: { language: string }
  /** 녹음 파일을 두는 서버의 폴더 */
  recordingsDir: string
  /** 회의(녹음, 가져오기)가 끝난 뒤 자동으로 할 일 */
  after: {
    /** 회의록의 할 일을 할 일 목록에 등록 */
    tasks: boolean
    /** 회의 결과 메일 초안 작성 */
    mail: boolean
    /** 발언자 구분 */
    speakers: boolean
  }
}

export interface MinutesState {
  meetingId: number
  running: boolean
  text: string
  error?: string
}

export interface ImportState {
  meetingId: number
  /** waiting: 앞선 파일 처리 대기, transcribing: 받아 적는 중, summarizing: 회의록 정리 중 */
  phase: 'waiting' | 'transcribing' | 'summarizing' | 'done' | 'error'
  /** 받아 적기 진행률 (0~1) */
  progress: number
  error?: string
}

/** 전체 검색 결과 한 건 */
export interface SearchResult {
  kind: 'meeting' | 'task' | 'event' | 'memo' | 'scrum'
  id: number
  title: string
  /** 찾은 말 주변의 글 */
  snippet: string
  /** 회의·일정은 일시, 할 일은 기한, 데일리 스크럼은 날짜 */
  date: string | null
  done?: boolean
}

/** 메일 다듬기 요청 */
export interface MailRequest {
  text: string
  tone: 'polite' | 'soft' | 'concise' | 'friendly' | 'firm' | 'apology' | 'thanks' | 'decline'
  audience: 'none' | 'boss' | 'peer' | 'customer' | 'partner'
  length: 'same' | 'shorter' | 'longer'
  language: 'ko' | 'en'
  /** 추가로 반영할 요청 (선택) */
  note?: string
}

/** 문서 Q&A에 등록한 문서 */
export interface RagDoc {
  id: number
  title: string
  /** 분류. 빈 문자열이면 미분류 */
  category: string
  /** 등록한 파일의 원래 경로. 직접 적은 글이면 빈 문자열 */
  sourcePath: string
  chars: number
  /** 검색 단위(대목) 수 */
  chunks: number
  createdAt: string
}

export type RagDocPatch = Partial<Pick<RagDoc, 'title' | 'category'>>

export interface RagCategory {
  name: string
  docs: number
}

export interface RagAddResult {
  added: RagDoc[]
  failed: { file: string; error: string }[]
}

/** 답의 근거가 된 문서 대목 */
export interface RagSource {
  /** 답에서 [1], [2]로 가리키는 번호 */
  n: number
  /** 등록한 문서의 ID. 회의록·메모에서 찾은 것이면 0 */
  docId: number
  /** 어디에서 찾았는지 */
  kind?: 'doc' | 'meeting' | 'memo'
  /** 회의록·메모이면 그 회의나 메모의 ID */
  refId?: number
  title: string
  /** 문서 안의 위치: "3쪽", "시트 매출" 등 */
  label: string
  text: string
}

export interface RagMessage {
  id: number
  /** 어느 분류의 대화인지. "*"는 전체 */
  category: string
  role: 'user' | 'assistant'
  content: string
  sources: RagSource[]
  createdAt: string
}

/** idle: 아직 실행 안 함, stopped: 도중에 멈춤 */
export type WorkOrderStatus = 'idle' | 'running' | 'done' | 'error' | 'stopped'

/** 작업 지시: 적어 둔 지시를 이 PC의 Claude Code(구독 요금제)로 실행한다. */
export interface WorkOrder {
  id: number
  title: string
  instruction: string
  /** 작업할 폴더. 비워 두면 작업 지시마다 따로 만든 빈 폴더에서 실행한다. */
  folder: string
  /** 파일을 만들고 고치는 것을 허용할지 */
  allowEdits: boolean
  /** 명령 실행까지 확인 없이 허용할지 (화면 테스트, 캡쳐, Excel·Word 문서 생성 등에 필요) */
  allowCommands: boolean
  status: WorkOrderStatus
  /** 마지막 실행의 최종 답변 (Markdown) */
  result: string
  /** 마지막 실행의 진행 기록: 중간에 쓴 글과 사용한 도구 */
  log: string
  error: string
  startedAt: string | null
  finishedAt: string | null
  createdAt: string
  updatedAt: string
  /** 실행 중일 때만: Claude에게서 마지막으로 소식(글, 도구 사용, 생각)이 온 시각 */
  activityAt?: string
  /** 앞선 실행의 대화를 이어서 지시할 수 있는지 */
  canContinue: boolean
  /** 할 일에서 만든 작업 지시이면 그 할 일. 끝나면 결과를 그 할 일의 메모에 붙인다. */
  taskId: number | null
}

export type WorkOrderPatch = Partial<Pick<WorkOrder, 'title' | 'instruction' | 'folder' | 'allowEdits' | 'allowCommands' | 'taskId'>>

/** 이 PC의 Claude Code 설치·로그인 상태 */
export interface ClaudeCliStatus {
  ok: boolean
  /** claude.ai 구독으로 로그인돼 있는지 */
  subscription?: boolean
  /** 구독 종류 (예: max, pro) */
  plan?: string
  error?: string
}

export type SttState = 'stopped' | 'starting' | 'ready' | 'error'

export interface SystemStatus {
  db: { ok: boolean; error?: string }
  stt: { state: SttState; error?: string }
  /** models는 Ollama에 설치된 모델 목록, provider는 지금 쓰는 쪽 */
  llm: { ok: boolean; models: string[]; error?: string; provider: 'ollama' | 'claude' }
}

export interface Api {
  status(): Promise<SystemStatus>
  getConfig(): Promise<AppConfig>
  setConfig(config: AppConfig): Promise<SystemStatus>
  chooseDirectory(current: string): Promise<string | null>

  listMeetings(query: string): Promise<MeetingSummary[]>
  getMeeting(id: number): Promise<Meeting | null>
  createMeeting(patch: MeetingPatch): Promise<Meeting>
  updateMeeting(id: number, patch: MeetingPatch): Promise<Meeting>
  deleteMeeting(id: number): Promise<void>
  listPeople(): Promise<string[]>
  /** 녹음 파일을 골라 회의로 등록하고 받아 적기를 시작한다. 만들어진 회의 ID들을 돌려준다. */
  importAudio(): Promise<number[]>
  getImportState(id: number): Promise<ImportState | null>

  listTasks(): Promise<Task[]>
  createTask(patch: TaskPatch): Promise<Task>
  updateTask(id: number, patch: TaskPatch): Promise<Task>
  deleteTask(id: number): Promise<void>
  /** 회의록의 "할 일" 항목을 할 일로 등록한다. 새로 등록된 개수를 돌려준다. */
  importMeetingTasks(meetingId: number): Promise<number>

  listSprints(): Promise<Sprint[]>
  createSprint(patch: SprintPatch): Promise<Sprint>
  updateSprint(id: number, patch: SprintPatch): Promise<Sprint>
  deleteSprint(id: number): Promise<void>
  /** 스프린트를 종료한다. 끝내지 못해 백로그로 돌아간 할 일의 수를 돌려준다. */
  completeSprint(id: number): Promise<number>
  listScrumLogs(): Promise<ScrumLog[]>
  saveScrumLog(patch: ScrumLogPatch): Promise<ScrumLog>
  deleteScrumLog(id: number): Promise<void>

  /** 회의, 할 일, 일정, 메모, 데일리 스크럼을 한 번에 찾는다. */
  search(query: string): Promise<SearchResult[]>
  /** 기간(YYYY-MM-DD) 동안의 업무를 모아 보고서 초안(Markdown)을 만든다. */
  buildReport(from: string, to: string, title: string): Promise<string>
  /** 초안을 로컬 모델로 보고서 문체로 다듬는다. 진행 중인 글은 onReportProgress로 온다. */
  polishReport(draft: string): Promise<string>
  /** 보고서를 파일로 저장한다. 저장한 경로를 돌려준다. */
  exportReport(markdown: string, fileName: string): Promise<string | null>
  onReportProgress(cb: (text: string) => void): () => void

  /** 메일 초안을 고른 말투로 다시 쓴다. 진행 중인 글은 onMailProgress로 온다. */
  rewriteMail(request: MailRequest): Promise<string>
  /** 진행 중인 메일 다듬기를 멈춘다. */
  cancelMail(): Promise<void>
  onMailProgress(cb: (text: string) => void): () => void

  ragDocs(): Promise<RagDoc[]>
  ragCategories(): Promise<RagCategory[]>
  /** 등록할 문서 파일을 고른다. 고른 경로들을 돌려준다. */
  ragPickFiles(): Promise<string[]>
  ragAddFiles(paths: string[], category: string): Promise<RagAddResult>
  ragAddText(title: string, text: string, category: string): Promise<RagDoc>
  ragUpdateDoc(id: number, patch: RagDocPatch): Promise<RagDoc>
  ragDeleteDoc(id: number): Promise<void>
  /** category: 분류 이름, "*"는 전체 */
  ragMessages(category: string): Promise<RagMessage[]>
  /** 그 분류의 문서만 검색해 답한다. 질문과 답을 돌려준다. 쓰는 중인 답은 onRagProgress로 온다. */
  ragAsk(category: string, question: string): Promise<RagMessage[]>
  ragCancel(): Promise<void>
  ragClear(category: string): Promise<void>
  onRagProgress(cb: (progress: { category: string; text: string }) => void): () => void

  listOrders(): Promise<WorkOrder[]>
  createOrder(patch: WorkOrderPatch): Promise<WorkOrder>
  updateOrder(id: number, patch: WorkOrderPatch): Promise<WorkOrder>
  deleteOrder(id: number): Promise<void>
  /** 지시 내용을 이 PC의 Claude Code로 실행한다. 진행 상황은 onOrder로 온다. */
  startOrder(id: number): Promise<WorkOrder>
  /** 끝난 작업의 대화를 이어서 추가 지시를 한다. */
  continueOrder(id: number, text: string): Promise<WorkOrder>

  listAttachments(kind: AttachmentOwner, id: number): Promise<Attachment[]>
  /** 파일을 골라 붙인다. 붙인 뒤의 전체 목록을 돌려준다. */
  addAttachments(kind: AttachmentOwner, id: number): Promise<Attachment[]>
  openAttachment(id: number): Promise<void>
  revealAttachment(id: number): Promise<void>
  deleteAttachment(id: number): Promise<void>

  /** 알림 창: 지금 떠 있는 알림들 */
  listAlerts(): Promise<TaskAlert[]>
  /** 알림을 확인하고 닫는다. id를 주지 않으면 모두 닫는다. */
  dismissAlert(id?: number): Promise<void>
  /** 몇 분 뒤에 다시 알린다. */
  snoozeAlert(id: number, minutes: number): Promise<void>
  completeAlert(id: number): Promise<void>
  /** 본 창을 열어 그 할 일을 보여 준다. */
  openAlertTask(id: number): Promise<void>
  resizeAlerts(height: number): Promise<void>
  onAlerts(cb: (alerts: TaskAlert[]) => void): () => void
  /** 알림 창에서 "열기"를 눌렀을 때 (본 창이 그 할 일을 연다) */
  onOpenTask(cb: (taskId: number) => void): () => void

  /** 자동으로 검색 대상에 포함되는 회의록과 메모의 수 */
  ragBuiltins(): Promise<{ meetings: number; memos: number }>
  /** 빠른 입력 창을 닫는다. changed: 할 일이나 메모를 추가했는지 */
  quickClose(changed: boolean): Promise<void>
  /** 바탕화면 할 일 창에서 할 일을 바꿨다고 알린다 (본 창이 다시 읽는다). */
  deskChanged(): Promise<void>
  /** 바탕화면 할 일 창에서 본 창을 연다. */
  deskOpenMain(): Promise<void>
  /** 바탕화면 할 일 창의 높이를 내용에 맞춘다. */
  deskResize(height: number): Promise<void>
  /** 뒤에서 메모가 바뀌었을 때 (빠른 입력) */
  onMemosChanged(cb: () => void): () => void
  /** 빠른 입력 창이 다시 떴을 때 (입력 칸을 비우고 포커스를 준다) */
  onQuickShown(cb: () => void): () => void
  stopOrder(id: number): Promise<void>
  /** 작업한 폴더를 탐색기로 연다. */
  openOrderFolder(id: number): Promise<void>
  orderCliStatus(): Promise<ClaudeCliStatus>
  onOrder(cb: (order: WorkOrder) => void): () => void

  /** 지금 설정된 글쓰기 모델을 짧게 불러 연결을 확인한다. 받은 답을 돌려준다. */
  testAi(): Promise<string>

  listEvents(): Promise<CalendarEvent[]>
  createEvent(patch: EventPatch): Promise<CalendarEvent>
  updateEvent(id: number, patch: EventPatch): Promise<CalendarEvent>
  deleteEvent(id: number): Promise<void>

  listMemos(): Promise<Memo[]>
  /** columns: 메모판 한 줄에 들어가는 메모지 수 (빈자리를 찾는 데 쓴다) */
  createMemo(patch: MemoPatch, columns: number): Promise<Memo>
  memoToTask(memoId: number): Promise<Memo>
  taskToMemo(taskId: number, columns: number): Promise<Memo>
  /** boardWidth: 메모판의 폭 (픽셀). 이 폭에 맞춰 줄을 바꾼다. */
  tidyMemos(boardWidth: number): Promise<Memo[]>
  updateMemo(id: number, patch: MemoPatch): Promise<Memo>
  deleteMemo(id: number): Promise<void>

  recStart(id: number): Promise<void>
  recAudioChunk(id: number, chunk: Uint8Array): Promise<void>
  recSpeech(id: number, startMs: number, endMs: number, pcm16: Uint8Array): Promise<void>
  recStop(id: number, finalAudio: Uint8Array | null, durationMs: number): Promise<Meeting>

  readAudio(id: number): Promise<Uint8Array | null>
  revealAudio(id: number): Promise<void>
  regenerateMinutes(id: number): Promise<void>
  getMinutesState(id: number): Promise<MinutesState | null>
  exportMinutes(id: number): Promise<string | null>

  onSegment(cb: (segment: Segment) => void): () => void
  onMinutes(cb: (state: MinutesState) => void): () => void
  onSttState(cb: (state: { state: SttState; error?: string }) => void): () => void
  onMeetingChanged(cb: (id: number) => void): () => void
  onImport(cb: (state: ImportState) => void): () => void

  /** 녹음에서 발언자를 구분한다. count를 주면 그 인원수로 나눈다. */
  diarize(meetingId: number, count?: number): Promise<void>
  /** 발언자 번호에 이름을 붙인다. 빈 이름이면 이름을 지운다. */
  renameSpeaker(meetingId: number, speaker: number, name: string): Promise<Meeting>
  /** 회의 결과 메일 초안을 (다시) 만든다. */
  writeFollowupMail(meetingId: number): Promise<void>
  saveFollowupMail(meetingId: number, text: string): Promise<void>
  getMeetingJobs(meetingId: number): Promise<MeetingJobState[]>
  onMeetingJob(cb: (state: MeetingJobState) => void): () => void
  /** 뒤에서 할 일 목록이 바뀌었을 때 (회의록의 할 일 자동 등록) */
  onTasksChanged(cb: () => void): () => void
  /** 뒤에서 끝난 작업을 알리는 한 줄 안내 */
  onNotice(cb: (message: string) => void): () => void
}
