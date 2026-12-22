export type Scope = 'enterprise' | 'platform'
export type PageKind =
  'dashboard' | 'document' | 'master' | 'stock' | 'report' | 'workflow' | 'drafts' | 'readonly'

export interface Column {
  key: string
  label: string
  width?: number
  format?: 'money' | 'number' | 'status'
}

export interface PageDefinition {
  key: string
  title: string
  group: string
  icon: string
  kind: PageKind
  endpoint?: string
  prefix?: string
  columns?: Column[]
}

export interface MenuGroup {
  label: string
  icon: string
  pages: PageDefinition[]
}

export interface Identity {
  id: string
  name: string
  username: string
  scope: Scope
  tenantCode: string
  tenantName: string
  roles: string[]
  roleIds?: string[]
  menuKeys: string[]
  permissions: string[]
  permissionVersion: number
  menus?: {
    key: string
    label: string
    icon: string
    pages: { key: string; title: string; icon: string }[]
  }[]
}

export interface Credentials {
  scope: Scope
  tenantCode: string
  username: string
  password: string
}

export interface Session {
  accessToken: string
  expiresIn: number
  sessionId: string
  permissionVersion: number
}

export type Row = Record<string, string | number | boolean | undefined> & { id: string }
export interface ListQuery {
  keyword: string
  status: string
  approvalStatus?: string
  pageNum: number
  pageSize: number
  warehouse?: string
}
export interface PageResult<T> {
  list: T[]
  total: number
}

export interface DocumentLine {
  sku: string
  name: string
  unit: string
  factor: number
  quantity: number
  price: number
}

export interface Draft {
  id: string
  type: string
  date: string
  partner: string
  partnerId?: string
  warehouse: string
  warehouseId?: string
  department: string
  departmentId?: string
  applicant: string
  applicantId?: string
  remark: string
  lines: DocumentLine[]
  updatedAt: string
  version: number
}
