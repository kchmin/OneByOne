import { http } from './http'

export { ApiError } from './http'

export interface Health {
  status: string
  time: string
}

/**
 * 서버 API. 기존 앱의 window.api(shared/types.ts의 Api)를 대신한다.
 * 기능을 옮길 때마다 같은 이름의 함수를 여기에 더한다.
 */
export const api = {
  health: () => http.get<Health>('/health')
}
