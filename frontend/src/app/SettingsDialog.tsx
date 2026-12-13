import { useEffect, useState, useSyncExternalStore, type ReactNode } from 'react'
import { toast } from 'sonner'
import { api, errorMessage } from '@/api'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { getRecState, subscribeRec } from '@/meeting/recorder'
import { getRecordingPrefs, saveRecordingPrefs } from '@/meeting/recordingPrefs'
import type { AppConfig, AudioSource, SystemStatus } from '@/shared/types'

const CLAUDE_MODELS = [
  ['claude-opus-5-5', 'Claude Opus 5.5 (기본)'],
  ['claude-sonnet-5-5', 'Claude Sonnet 5.5 (빠르고 저렴)'],
  ['claude-haiku-5-5', 'Claude Haiku 5.5 (가장 빠르고 저렴)'],
  ['claude-fable-5-2', 'Claude Fable 5.2 (가장 높은 성능)']
] as const

const LANGUAGES = [
  ['ko', '한국어'],
  ['en', '영어'],
  ['ja', '일본어'],
  ['zh', '중국어'],
  ['auto', '자동 감지']
] as const

/** Select는 빈 값을 고를 수 없어서 "자동 선택"을 이 값으로 나타낸다. */
const AUTO_MODEL = '__auto__'

type Props = {
  open: boolean
  onClose: () => void
}

type Loaded = { config: AppConfig; status: SystemStatus }

/** 설정 창. 열 때마다 서버에서 설정과 상태를 새로 읽는다. */
export function SettingsDialog({ open, onClose }: Props) {
  return (
    <Dialog open={open} onOpenChange={(next) => !next && onClose()}>
      <DialogContent className="flex max-h-[85vh] flex-col gap-0 p-0 sm:max-w-2xl">
        <DialogHeader className="border-b p-6 pb-4">
          <DialogTitle>설정</DialogTitle>
          <DialogDescription>글쓰기 모델, 음성 인식, 회의가 끝난 뒤 할 일을 정합니다.</DialogDescription>
        </DialogHeader>
        {open && <SettingsBody onClose={onClose} />}
      </DialogContent>
    </Dialog>
  )
}

/** 이 브라우저에서 고를 수 있는 마이크. 마이크를 한 번도 허용한 적이 없으면 이름 없이 온다. */
function useMicrophones(): MediaDeviceInfo[] {
  const [mics, setMics] = useState<MediaDeviceInfo[]>([])
  useEffect(() => {
    let ignore = false
    navigator.mediaDevices
      ?.enumerateDevices()
      .then((devices) => !ignore && setMics(devices.filter((device) => device.kind === 'audioinput' && device.deviceId)))
      .catch(() => undefined)
    return () => {
      ignore = true
    }
  }, [])
  return mics
}

/** 마이크 목록에서 "기본 마이크"를 뜻하는 값 (Select는 빈 문자열을 값으로 쓸 수 없다) */
const DEFAULT_MIC = 'default-mic'

function SettingsBody({ onClose }: { onClose: () => void }) {
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [form, setForm] = useState<AppConfig | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [isSaving, setIsSaving] = useState(false)
  const [prefs, setPrefs] = useState(getRecordingPrefs)
  const mics = useMicrophones()
  // 녹음 중에는 설정을 바꿀 수 없다. (서버도 거절한다.)
  const isLocked = useSyncExternalStore(subscribeRec, getRecState).phase !== 'idle'
  const [isTesting, setIsTesting] = useState(false)
  const [tested, setTested] = useState<{ ok: boolean; message: string } | null>(null)

  useEffect(() => {
    let ignore = false
    Promise.all([api.getConfig(), api.status()])
      .then(([config, status]) => {
        if (ignore) return
        setLoaded({ config, status })
        setForm(config)
      })
      .catch((cause: unknown) => !ignore && setError(errorMessage(cause)))
    return () => {
      ignore = true
    }
  }, [])

  if (!loaded || !form) {
    return (
      <div className="p-6">
        {error ? (
          <p role="alert" className="text-destructive">설정을 불러오지 못했습니다. {error}</p>
        ) : (
          <p className="text-muted-foreground">불러오는 중…</p>
        )}
      </div>
    )
  }

  const { status } = loaded
  const { db } = form

  const handleSave = async () => {
    setIsSaving(true)
    setError(null)
    try {
      const nextStatus = await api.setConfig(form)
      saveRecordingPrefs(prefs)
      // 입력한 API 키가 화면 쪽에 남지 않도록, 저장된 설정을 다시 받는다.
      const config = await api.getConfig()
      setLoaded({ config, status: nextStatus })
      setForm(config)
      toast('설정을 저장했습니다.')
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setIsSaving(false)
    }
  }

  /** 지금 입력한 설정을 저장한 뒤 글쓰기 모델을 짧게 한 번 불러 본다. */
  const handleTest = async () => {
    setIsTesting(true)
    setTested(null)
    setError(null)
    try {
      const nextStatus = await api.setConfig(form)
      saveRecordingPrefs(prefs)
      const config = await api.getConfig()
      setLoaded({ config, status: nextStatus })
      setForm(config)
      const answer = await api.testAi()
      setTested({ ok: true, message: `연결되었습니다. (응답: ${answer})` })
    } catch (cause) {
      setTested({ ok: false, message: errorMessage(cause) })
    } finally {
      setIsTesting(false)
    }
  }

  return (
    <>
      <div className="flex min-h-0 flex-col gap-8 overflow-y-auto p-6">
        {error && (
          <p role="alert" className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-destructive">
            {error}
          </p>
        )}

        <Section
          title="PostgreSQL"
          badge={
            status.db.ok ? (
              <Badge variant="secondary" className="text-success">연결됨</Badge>
            ) : (
              <Badge variant="secondary" className="text-destructive">연결 안 됨</Badge>
            )
          }
        >
          <dl className="grid grid-cols-2 gap-x-4 gap-y-3 sm:grid-cols-4">
            <Info label="호스트" value={db.host} />
            <Info label="포트" value={String(db.port)} />
            <Info label="사용자" value={db.user} />
            <Info label="데이터베이스" value={db.database} />
          </dl>
          <p className="text-xs text-muted-foreground">
            기존 앱(WorkLog)이 쓰던 데이터베이스입니다. 접속 정보는 서버를 시작할 때 정해지며 여기서 바꿀 수 없습니다.
          </p>
          {!status.db.ok && status.db.error && <p className="text-destructive">{status.db.error}</p>}
        </Section>

        <Section title="녹음과 음성 인식">
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="녹음할 소리 (이 브라우저)" htmlFor="audio-source">
              <Select
                value={prefs.audioSource}
                onValueChange={(audioSource) => setPrefs({ ...prefs, audioSource: audioSource as AudioSource })}
              >
                <SelectTrigger id="audio-source" className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="mic">마이크 (회의실에서 직접 녹음)</SelectItem>
                  <SelectItem value="both">마이크 + PC 소리 (화상회의: 내 목소리와 상대방 목소리 모두)</SelectItem>
                  <SelectItem value="system">PC에서 재생되는 소리만 (동영상 등)</SelectItem>
                </SelectContent>
              </Select>
            </Field>
            <Field label="마이크 (이 브라우저)" htmlFor="mic-device">
              <Select
                value={prefs.micDeviceId || DEFAULT_MIC}
                disabled={prefs.audioSource === 'system'}
                onValueChange={(value) => setPrefs({ ...prefs, micDeviceId: value === DEFAULT_MIC ? '' : value })}
              >
                <SelectTrigger id="mic-device" className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={DEFAULT_MIC}>기본 마이크</SelectItem>
                  {/* 저장해 둔 마이크가 지금 목록에 없어도 고른 값은 보여 준다. */}
                  {prefs.micDeviceId && !mics.some((mic) => mic.deviceId === prefs.micDeviceId) && (
                    <SelectItem value={prefs.micDeviceId}>저장해 둔 마이크</SelectItem>
                  )}
                  {mics
                    .filter((mic) => mic.deviceId !== 'default' && mic.deviceId !== 'communications')
                    .map((mic, index) => (
                      <SelectItem key={mic.deviceId} value={mic.deviceId}>
                        {mic.label || `마이크 ${index + 1}`}
                      </SelectItem>
                    ))}
                </SelectContent>
              </Select>
            </Field>
            {prefs.audioSource !== 'mic' && (
              <p className="text-xs text-muted-foreground sm:col-span-2">
                PC 소리는 녹음을 시작할 때 브라우저가 띄우는 화면 공유 창에서 화면(전체 화면)을 고르고 "시스템 오디오도
                공유"를 켜야 녹음됩니다. Windows의 Chrome과 Edge에서 됩니다.
                {prefs.audioSource === 'both' &&
                  ' 이어폰이나 헤드셋 사용을 권장합니다. 스피커로 들으면 상대방 목소리가 마이크에도 다시 들어가 겹쳐 녹음됩니다.'}
              </p>
            )}
            <Field label="회의 언어" htmlFor="stt-language">
              <Select value={form.stt.language} onValueChange={(language) => setForm({ ...form, stt: { language } })}>
                <SelectTrigger id="stt-language" className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {LANGUAGES.map(([code, name]) => (
                    <SelectItem key={code} value={code}>{name}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </Field>
            <Field label="녹음 파일 저장 폴더 (서버)" htmlFor="recordings-dir">
              <Input
                id="recordings-dir"
                value={form.recordingsDir}
                onChange={(event) => setForm({ ...form, recordingsDir: event.target.value })}
              />
            </Field>
          </div>
        </Section>

        <Section title="회의가 끝나면 자동으로">
          <div className="flex flex-col gap-3">
            <Check
              id="after-tasks"
              label="회의록의 할 일을 할 일 목록에 등록"
              checked={form.after.tasks}
              onChange={(tasks) => setForm({ ...form, after: { ...form.after, tasks } })}
            />
            <Check
              id="after-mail"
              label="참석자에게 보낼 회의 결과 메일 초안 쓰기"
              checked={form.after.mail}
              onChange={(mail) => setForm({ ...form, after: { ...form.after, mail } })}
            />
            <Check
              id="after-speakers"
              label="발언자 구분 (목소리를 비교해 누가 말했는지 나누기)"
              checked={form.after.speakers}
              onChange={(speakers) => setForm({ ...form, after: { ...form.after, speakers } })}
            />
          </div>
        </Section>

        <Section
          title="글쓰기 모델 (회의록 · 보고서 · 메일)"
          badge={
            status.llm.ok ? (
              <Badge variant="secondary" className="text-success">사용 가능</Badge>
            ) : (
              <Badge variant="secondary" className="text-warning">사용 불가</Badge>
            )
          }
        >
          <Field label="사용할 모델" htmlFor="ai-provider">
            <Select
              value={form.ai.provider}
              onValueChange={(provider) =>
                setForm({ ...form, ai: { ...form.ai, provider: provider as AppConfig['ai']['provider'] } })
              }
            >
              <SelectTrigger id="ai-provider" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="ollama">이 PC의 로컬 모델 (Ollama) — 내용이 밖으로 나가지 않음</SelectItem>
                <SelectItem value="claude">Claude (Anthropic) — 품질이 좋지만 인터넷과 API 키 필요</SelectItem>
              </SelectContent>
            </Select>
          </Field>

          {form.ai.provider === 'ollama' ? (
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Ollama 주소" htmlFor="ollama-url">
                <Input
                  id="ollama-url"
                  value={form.ollama.url}
                  onChange={(event) => setForm({ ...form, ollama: { ...form.ollama, url: event.target.value } })}
                />
              </Field>
              <Field label="모델" htmlFor="ollama-model">
                <Select
                  value={form.ollama.model || AUTO_MODEL}
                  onValueChange={(model) =>
                    setForm({ ...form, ollama: { ...form.ollama, model: model === AUTO_MODEL ? '' : model } })
                  }
                >
                  <SelectTrigger id="ollama-model" className="w-full">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value={AUTO_MODEL}>자동 선택</SelectItem>
                    {/* 저장된 모델이 지금 목록에 없어도 고른 값이 보이게 한다. */}
                    {[...new Set([...status.llm.models, ...(form.ollama.model ? [form.ollama.model] : [])])].map(
                      (model) => (
                        <SelectItem key={model} value={model}>{model}</SelectItem>
                      )
                    )}
                  </SelectContent>
                </Select>
              </Field>
            </div>
          ) : (
            <>
              <div className="grid gap-4 sm:grid-cols-2">
                <Field
                  label={`API 키${form.ai.hasClaudeKey ? ' (저장됨 · 바꿀 때만 입력)' : ''}`}
                  htmlFor="claude-key"
                >
                  <Input
                    id="claude-key"
                    type="password"
                    autoComplete="off"
                    placeholder={form.ai.hasClaudeKey ? '저장된 키 사용 중' : 'sk-ant-…'}
                    value={form.ai.claudeKey}
                    onChange={(event) => setForm({ ...form, ai: { ...form.ai, claudeKey: event.target.value } })}
                  />
                </Field>
                <Field label="모델" htmlFor="claude-model">
                  <Select
                    value={form.ai.claudeModel}
                    onValueChange={(claudeModel) => setForm({ ...form, ai: { ...form.ai, claudeModel } })}
                  >
                    <SelectTrigger id="claude-model" className="w-full">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {CLAUDE_MODELS.map(([id, name]) => (
                        <SelectItem key={id} value={id}>{name}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>
              </div>
              <p className="text-xs text-warning">
                Claude를 고르면 회의 발언 기록, 보고서 초안, 메일 내용이 Anthropic 서버로 전송되고 사용량만큼 요금이
                나옵니다. 녹음 파일과 음성 인식은 계속 서버 안에서만 처리됩니다. API 키는 platform.claude.com에서
                발급받습니다.
              </p>
            </>
          )}
          <div className="flex flex-wrap items-center gap-3">
            <Button
              variant="secondary"
              disabled={isTesting || isSaving || isLocked}
              title="지금 입력한 설정을 저장한 뒤 짧게 한 번 불러 봅니다"
              onClick={() => void handleTest()}
            >
              {isTesting ? '확인 중…' : '저장하고 연결 확인'}
            </Button>
            {tested && (
              <span role="status" className={tested.ok ? 'text-success' : 'text-warning'}>
                {tested.message}
              </span>
            )}
          </div>
          {form.ai.provider === 'ollama' && status.llm.models.length === 0 && (
            <p className="text-xs text-warning">
              Ollama에 연결되지 않았습니다. 녹음과 발언 기록은 되지만 회의록 정리, 보고서 다듬기, 메일 다듬기는 되지
              않습니다.
            </p>
          )}
        </Section>
      </div>

      <DialogFooter className="mx-0 mb-0 items-center p-4">
        {isLocked && <span className="mr-auto text-xs text-warning">녹음 중에는 설정을 바꿀 수 없습니다.</span>}
        <Button variant="secondary" onClick={onClose}>닫기</Button>
        <Button disabled={isSaving || isTesting || isLocked} onClick={() => void handleSave()}>{isSaving ? '저장 중…' : '저장'}</Button>
      </DialogFooter>
    </>
  )
}

function Section({ title, badge, children }: { title: string; badge?: ReactNode; children: ReactNode }) {
  return (
    <section className="flex flex-col gap-4">
      <div className="flex items-center gap-2">
        <h3>{title}</h3>
        {badge}
      </div>
      {children}
    </section>
  )
}

function Field({ label, htmlFor, children }: { label: string; htmlFor: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={htmlFor}>{label}</Label>
      {children}
    </div>
  )
}

function Info({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex flex-col gap-0.5">
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="font-mono text-[13px]">{value || '-'}</dd>
    </div>
  )
}

function Check({
  id,
  label,
  checked,
  onChange
}: {
  id: string
  label: string
  checked: boolean
  onChange: (checked: boolean) => void
}) {
  return (
    <div className="flex items-center gap-2">
      <Checkbox id={id} checked={checked} onCheckedChange={(value) => onChange(value === true)} />
      <Label htmlFor={id} className="font-normal">{label}</Label>
    </div>
  )
}
