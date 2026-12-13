import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, http } from './http'

const respond = (status: number, body: string) =>
  vi.stubGlobal('fetch', vi.fn(async () => new Response(body, { status })))

afterEach(() => vi.unstubAllGlobals())

describe('http', () => {
  it('/api 아래의 주소로 요청하고 응답을 돌려준다', async () => {
    respond(200, '{"status":"ok"}')
    await expect(http.get('/health')).resolves.toEqual({ status: 'ok' })
    expect(fetch).toHaveBeenCalledWith('/api/health', expect.objectContaining({ method: 'GET' }))
  })

  it('본문을 JSON으로 보낸다', async () => {
    respond(200, '{}')
    await http.post('/tasks', { title: '보고서' })
    expect(fetch).toHaveBeenCalledWith(
      '/api/tasks',
      expect.objectContaining({ method: 'POST', body: '{"title":"보고서"}' })
    )
  })

  it('내용이 없는 응답은 null로 돌려준다', async () => {
    respond(200, '')
    await expect(http.delete('/tasks/1')).resolves.toBeNull()
  })

  it('서버의 오류 응답을 ApiError로 바꾼다', async () => {
    respond(400, '{"code":"invalid","message":"입력한 내용을 확인해 주세요.","fields":{"title":"비어 있습니다"}}')
    const error = await http.post('/tasks', {}).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 400, code: 'invalid', fields: { title: '비어 있습니다' } })
  })

  it('형식이 다른 오류 응답도 ApiError로 바꾼다', async () => {
    respond(502, '<html>Bad Gateway</html>')
    await expect(http.get('/health')).rejects.toMatchObject({ status: 502, code: 'unknown' })
  })

  it('서버에 닿지 못하면 network 오류를 던진다', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('failed') }))
    await expect(http.get('/health')).rejects.toMatchObject({ status: 0, code: 'network' })
  })
})
