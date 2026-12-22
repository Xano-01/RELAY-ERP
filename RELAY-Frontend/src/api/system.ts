import type { Scope } from './types'
import { getSession, request } from './http'
export type ResourceType = 'DIRECTORY' | 'PAGE' | 'BUTTON'
export type Publication = 'ALL' | 'SELECTED' | 'NONE' | 'DEFAULT'
export interface Resource {
  publication?: Publication
  tenantCodes?: string[]
  key: string
  parentKey: string
  realm: Scope
  type: ResourceType
  title: string
  routeKey?: string
  permissionCode?: string
  icon: string
  sortOrder: number
  enabled: boolean
  version: number
}
export interface RouteOption {
  key: string
  title: string
  realm: Scope
}
export interface TenantOption {
  code: string
  name: string
  enabled: boolean
}
export interface Assignment {
  resourceKey: string
  tenantCode: string
  tenantName: string
  roleName?: string
}
export interface ResourceCatalog {
  publication?: Record<string, Publication>
  assignments?: Assignment[]
  builtins?: string[]
  resources: Resource[]
  registeredRoutes: RouteOption[]
  permissionVersion: number
}
export interface DictType {
  deletable?: boolean
  id: string
  code: string
  name: string
  remark: string
  enabled: boolean
  version: number
}
export interface DictItem {
  id: string
  typeId: string
  value: string
  label: string
  sortOrder: number
  enabled: boolean
  version: number
}
export interface Account {
  id: string
  name: string
  username: string
  enabled: boolean
  roleIds: string[]
}
export interface Role {
  enabled: boolean
  id: string
  name: string
  grants: string[]
}
const dictionaryOptionsCache = new Map<string, { expiresAt: number; result: Promise<DictItem[]> }>()
let dictionarySession = ''
function dictionaryOptions(code: string, includeDisabled = false) {
  return request<DictItem[]>({
    url: `/dictionaries/${encodeURIComponent(code)}`,
    params: { includeDisabled },
  })
}
function cachedDictionaryOptions(code: string, includeDisabled = false) {
  const session = getSession()
  if (!session) return dictionaryOptions(code, includeDisabled)
  const sessionKey = `${session.sessionId}:${session.permissionVersion}`
  if (dictionarySession !== sessionKey) {
    dictionaryOptionsCache.clear()
    dictionarySession = sessionKey
  }
  const key = `${code}:${includeDisabled}`
  const cached = dictionaryOptionsCache.get(key)
  if (cached && cached.expiresAt > Date.now()) return cached.result
  const result = dictionaryOptions(code, includeDisabled).catch((error) => {
    if (dictionaryOptionsCache.get(key)?.result === result) dictionaryOptionsCache.delete(key)
    throw error
  })
  dictionaryOptionsCache.set(key, { expiresAt: Date.now() + 30_000, result })
  return result
}
export const catalogApi = {
  resources: () => request<ResourceCatalog>({ url: '/platform/resources' }),
  remove: (key: string, version: number) =>
    request<void>({
      url: `/platform/resources/${encodeURIComponent(key)}`,
      method: 'delete',
      params: { version },
    }),
  save: (data: Resource) => request<Resource>({ url: '/platform/resources', method: 'post', data }),
  tenants: () => request<TenantOption[]>({ url: '/platform/tenant-options' }),
  resourceTenants: (key: string) =>
    request<string[]>({ url: `/platform/resources/${encodeURIComponent(key)}/tenants` }),
  saveTenants: (key: string, tenantCodes: string[]) =>
    request<void>({
      url: `/platform/resources/${encodeURIComponent(key)}/tenants`,
      method: 'put',
      data: { tenantCodes },
    }),
}
export const dictApi = {
  types: () => request<DictType[]>({ url: '/platform/dictionaries' }),
  deleteType: (id: string, version: number) =>
    request<void>({
      url: `/platform/dictionaries/${encodeURIComponent(id)}`,
      method: 'delete',
      params: { version },
    }),
  deleteItem: (id: string, version: number) =>
    request<void>({
      url: `/platform/dictionaries/items/${encodeURIComponent(id)}`,
      method: 'delete',
      params: { version },
    }),
  items: (id: string) =>
    request<DictItem[]>({ url: `/platform/dictionaries/${encodeURIComponent(id)}/items` }),
  saveType: (data: DictType) => request<DictType>({ url: '/platform/dictionaries', method: 'post', data }),
  saveItem: (data: DictItem) =>
    request<DictItem>({ url: '/platform/dictionaries/items', method: 'post', data }),
  options: dictionaryOptions,
  cachedOptions: cachedDictionaryOptions,
  clearOptionsCache: () => dictionaryOptionsCache.clear(),
}
export const roleApi = {
  accounts: () => request<Account[]>({ url: '/roles/accounts' }),
  saveAccount: (data: Account & { password?: string }) =>
    request<string>({ url: '/roles/accounts', method: 'post', data }),
  deleteAccount: (id: string) =>
    request<void>({ url: `/roles/accounts/${encodeURIComponent(id)}`, method: 'delete' }),
  resetAccountPassword: (id: string) =>
    request<void>({ url: `/roles/accounts/${encodeURIComponent(id)}/reset-password`, method: 'post' }),
  saveRole: (data: { id: string; name: string; enabled: boolean; resourceKeys: string[] }) =>
    request<string>({ url: '/roles', method: 'post', data }),
  roles: () => request<Role[]>({ url: '/roles' }),
  resources: () => request<Resource[]>({ url: '/roles/resources' }),
  save: (id: string, resourceKeys: string[]) =>
    request<void>({ url: `/roles/${encodeURIComponent(id)}/grants`, method: 'put', data: { resourceKeys } }),
}
