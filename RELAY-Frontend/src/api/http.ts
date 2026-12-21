import axios from 'axios'
import type { AxiosRequestConfig } from 'axios'
import type { Identity, Session } from './types'

const mode = import.meta.env.VITE_API_MODE || 'hybrid'
export const isMock = mode === 'mock'
export const businessMock = mode !== 'http'
const http = axios.create({
  baseURL: '/api/v1',
  timeout: 30000,
  withCredentials: true,
  headers: { 'X-Relay-Client': 'web' },
})
let session: Session | null = null
let sessionDeadline = 0
let generation = 0
let refreshTask: Promise<Session> | null = null
const listeners = new Set<(identity: Identity | null) => void>()
const broadcast =
  typeof BroadcastChannel !== 'undefined' && !isMock ? new BroadcastChannel('relay-session') : null
interface Envelope<T> {
  code: number | string
  message: string
  data: T
  traceId?: string
}
export class ApiError extends Error {
  constructor(
    public code: string,
    public status: number,
    message: string,
  ) {
    super(message)
  }
}
function errorOf(error: unknown): ApiError {
  if (error instanceof ApiError) return error
  if (axios.isAxiosError<Envelope<unknown>>(error))
    return new ApiError(
      String(error.response?.data?.code || 'NETWORK.ERROR'),
      error.response?.status || 0,
      error.response?.data?.message || '服务连接失败，请稍后重试',
    )
  return new ApiError('CLIENT.ERROR', 0, error instanceof Error ? error.message : '请求失败')
}
function publish(identity: Identity | null) {
  listeners.forEach((listener) => listener(identity))
}
export function onIdentityChange(listener: (identity: Identity | null) => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}
export const setSession = (value: Session | null) => {
  session = value
  sessionDeadline = value ? Date.now() + value.expiresIn * 1000 : 0
  generation++
}
export function announceSessionChange() {
  broadcast?.postMessage({ type: 'session-changed' })
}
function invalidate(notifyTabs = false) {
  setSession(null)
  publish(null)
  if (notifyTabs) announceSessionChange()
}
broadcast?.addEventListener('message', (event) => {
  if (event.data?.type === 'session-changed') invalidate()
})
export const getSession = () => session
export function sessionLock<T>(task: () => Promise<T>) {
  return navigator.locks ? navigator.locks.request('relay-session', task) : task()
}
function unwrap<T>(response: { status: number; data: Envelope<T> }): T {
  if (response.status === 204) return undefined as T
  if (response.data.code !== 0)
    throw new ApiError(String(response.data.code), response.status, response.data.message)
  return response.data.data
}
export async function sessionRequest<T>(path: string, data: unknown = {}): Promise<T> {
  try {
    return unwrap(await http.post<Envelope<T>>(path, data))
  } catch (error) {
    throw errorOf(error)
  }
}
export async function refreshSession() {
  if (!refreshTask) {
    const epoch = generation
    const previous = session
    refreshTask = (async () => {
      const next = await sessionLock(() => sessionRequest<Session>('/auth/session/refresh'))
      if (epoch !== generation || (previous && previous.sessionId !== next.sessionId))
        throw new ApiError('AUTH.SESSION.CHANGED', 401, '登录会话已变化')
      session = next
      sessionDeadline = Date.now() + next.expiresIn * 1000
      if (previous) {
        const identity = unwrap(
          await http.get<Envelope<Identity>>('/auth/me', {
            headers: { Authorization: `Bearer ${next.accessToken}`, 'X-Trace-Id': crypto.randomUUID() },
          }),
        )
        if (epoch !== generation) throw new ApiError('AUTH.SESSION.CHANGED', 401, '登录会话已变化')
        publish(identity)
      }
      return next
    })()
      .catch((error) => {
        const result = errorOf(error)
        if (epoch === generation && result.status === 401) invalidate(true)
        throw result
      })
      .finally(() => {
        refreshTask = null
      })
  }
  return refreshTask
}
export async function ensureFreshSession() {
  if (!isMock && session && sessionDeadline <= Date.now() + 5_000) await refreshSession()
}
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  if (!config.url?.startsWith('/') || config.url.startsWith('//')) throw new Error('无效的接口路径')
  const epoch = generation
  const method = (config.method || 'get').toLowerCase()
  const headers = {
    ...config.headers,
    'X-Trace-Id': crypto.randomUUID(),
    ...(method === 'get' ? {} : { 'Idempotency-Key': crypto.randomUUID() }),
    ...(session ? { Authorization: `Bearer ${session.accessToken}` } : {}),
  }
  const execute = async () => {
    const response = await http.request<Envelope<T>>({ ...config, headers })
    if (epoch !== generation) throw new ApiError('AUTH.SESSION.CHANGED', 401, '登录会话已变化')
    return unwrap(response)
  }
  try {
    return await execute()
  } catch (error) {
    const result = errorOf(error)
    if (result.status === 401 && epoch === generation) {
      if (['AUTH.AT.EXPIRED', 'AUTH.PV.CHANGED'].includes(result.code)) {
        const next = await refreshSession()
        if (method !== 'get')
          throw new ApiError('AUTH.RETRY_REQUIRED', 409, '登录状态或授权已更新，请确认后重新提交')
        Object.assign(headers, { Authorization: `Bearer ${next.accessToken}` })
        try {
          return await execute()
        } catch (retryError) {
          const retry = errorOf(retryError)
          if (retry.status === 401) invalidate(true)
          throw retry
        }
      }
      invalidate(true)
    }
    throw result
  }
}
