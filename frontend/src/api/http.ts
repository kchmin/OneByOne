/** 서버의 오류 응답 (백엔드의 ApiError와 같은 모양) */
export interface ApiErrorBody {
  code: string
  message: string
  fields: Record<string, string>
}

/** API 호출이 실패했을 때 던지는 오류 */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: Record<string, string>

  constructor(status: number, body: ApiErrorBody) {
    super(body.message)
    this.name = 'ApiError'
    this.status = status
    this.code = body.code
    this.fields = body.fields
  }
}

const isErrorBody = (value: unknown): value is ApiErrorBody =>
  typeof value === 'object' && value !== null && typeof (value as ApiErrorBody).code === 'string'

/** 화면에 보여 줄 오류 문구 */
export const errorMessage = (error: unknown) =>
  error instanceof ApiError ? error.message : '알 수 없는 오류가 났습니다.'

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  // 파일을 올릴 때는 FormData를 그대로 보낸다. Content-Type은 브라우저가 정한다.
  const isForm = body instanceof FormData
  // 녹음한 소리와 올리는 녹음 파일은 바이트 그대로 보낸다.
  const isBytes = body instanceof Uint8Array || body instanceof Blob
  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers:
        body === undefined || isForm
          ? undefined
          : { 'Content-Type': isBytes ? 'application/octet-stream' : 'application/json' },
      body: body === undefined ? undefined : isForm ? body : isBytes ? (body as BodyInit) : JSON.stringify(body)
    })
  } catch {
    throw new ApiError(0, { code: 'network', message: '서버에 연결할 수 없습니다.', fields: {} })
  }

  const text = await response.text()
  let data: unknown = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    // JSON이 아닌 응답 (프록시 오류 화면 등)
  }

  if (!response.ok) {
    throw new ApiError(
      response.status,
      isErrorBody(data)
        ? { ...data, fields: data.fields ?? {} }
        : { code: 'unknown', message: `요청을 처리하지 못했습니다. (${response.status})`, fields: {} }
    )
  }
  return data as T
}

export const http = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body?: unknown) => request<T>('PUT', path, body),
  patch: <T>(path: string, body?: unknown) => request<T>('PATCH', path, body),
  delete: <T = void>(path: string) => request<T>('DELETE', path)
}
