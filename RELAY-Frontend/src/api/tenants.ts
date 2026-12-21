import { request } from './http'
import type { TenantOption } from './system'

export interface TenantSummary extends TenantOption {
  industry: string
  admin: string
  username: string
  plan: string
  start: string
  expiry: string
  quota: number
  aiLimit: number
  expired: boolean
}

export function newCompany() {
  const date = new Date()
  const localDate = () =>
    [
      date.getFullYear(),
      String(date.getMonth() + 1).padStart(2, '0'),
      String(date.getDate()).padStart(2, '0'),
    ].join('-')
  const start = localDate()
  date.setFullYear(date.getFullYear() + 1)
  return {
    name: '',
    shortName: '',
    uscc: '',
    entity: '有限责任公司',
    industry: '',
    legal: '',
    founded: '',
    capital: undefined as number | undefined,
    region: '',
    address: '',
    office: '',
    contact: '',
    tel: '',
    email: '',
    admin: '',
    adminPhone: '',
    adminMail: '',
    username: 'admin',
    invoice: '',
    bank: '',
    account: '',
    billing: '',
    billAddress: '',
    finance: '',
    plan: '标准版',
    start,
    expiry: localDate(),
    quota: 200,
    aiLimit: 100,
    contract: '',
    remark: '',
  }
}
export type Company = ReturnType<typeof newCompany>
export const tenantApi = {
  list: () => request<TenantSummary[]>({ url: '/platform/tenants' }),
  create: (data: Company & { password: string }) =>
    request<Pick<TenantSummary, 'code' | 'name' | 'username'>>({
      url: '/platform/tenants',
      method: 'post',
      data,
    }),
}
