import {
  isMock,
  refreshSession,
  request,
  sessionRequest,
  setSession,
  sessionLock,
  announceSessionChange,
} from './http'
import type { Credentials, Identity, Session } from './types'
import { mockIdentity } from '@/mock/data'
const mockSessionKey = 'relay-demo-session'
export async function login(credentials: Credentials): Promise<Identity> {
  if (isMock) {
    const identity = mockIdentity(credentials)
    sessionStorage.setItem(
      mockSessionKey,
      JSON.stringify({
        scope: credentials.scope,
        tenantCode: credentials.tenantCode,
        username: credentials.username,
      }),
    )
    return identity
  }
  const session = await sessionLock(() => sessionRequest<Session>('/auth/session/login', credentials))
  setSession(session)
  announceSessionChange()
  try {
    return await request<Identity>({ url: '/auth/me' })
  } catch (error) {
    setSession(null)
    throw error
  }
}
export async function restore(): Promise<Identity | null> {
  if (isMock) {
    try {
      const saved = sessionStorage.getItem(mockSessionKey)
      return saved ? mockIdentity({ ...JSON.parse(saved), password: 'relay123' }) : null
    } catch {
      sessionStorage.removeItem(mockSessionKey)
      return null
    }
  }
  try {
    await refreshSession()
    return await request<Identity>({ url: '/auth/me' })
  } catch {
    setSession(null)
    return null
  }
}
export async function logout() {
  setSession(null)
  if (isMock) {
    sessionStorage.removeItem(mockSessionKey)
    return
  }
  try {
    await sessionLock(() => sessionRequest<void>('/auth/session/logout'))
  } finally {
    announceSessionChange()
  }
}
