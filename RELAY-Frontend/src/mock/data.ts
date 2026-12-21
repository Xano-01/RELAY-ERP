import { allPages, menuFor } from '@/router/menu'
import { approvalActions, approvalStatusOf } from '@/api/approval'
import type { ApprovalAction } from '@/api/approval'
import { mockApprovalRule, submitMockApproval, transitionMockApproval } from './approval'
import type { Credentials, Identity, ListQuery, PageDefinition, Row, Draft, PageResult } from '@/api/types'

export const companies = [
  { code: 'RELAY-SZ', name: '华东智造供应链有限公司' },
  { code: 'RELAY-SOUTH', name: '华南联创供应链有限公司' },
]
export const warehouses = ['苏州中心仓', '无锡周转仓', '昆山配件仓', '嘉兴备件仓']
export const suppliers = [
  '南通远川机电',
  '无锡宏达工业',
  '昆山启盛电子',
  '苏州铭泰精密',
  '嘉兴联创包装',
  '常州森科自动化',
]
export const customers = [
  '星环智能装备',
  '东陆机器人',
  '云帆精工',
  '启辰工业科技',
  '澄江自动化',
  '环宇精密制造',
]
export const products = [
  {
    code: 'SKU-001',
    name: '工业伺服电机',
    detail: '750W / 220V',
    price: 1280,
    unit: '台',
    category: '机电设备',
  },
  {
    code: 'SKU-002',
    name: '精密滚珠丝杆',
    detail: 'SFU1605-600',
    price: 365,
    unit: '件',
    category: '机械配件',
  },
  { code: 'SKU-003', name: '接近传感器', detail: 'M18 / PNP', price: 86, unit: '个', category: '电子元件' },
  {
    code: 'SKU-004',
    name: '工业防护手套',
    detail: '红色 / M',
    price: 13.5,
    unit: '双',
    category: '劳保用品',
  },
  {
    code: 'SKU-005',
    name: '工业防护手套',
    detail: '蓝色 / L',
    price: 13.5,
    unit: '双',
    category: '劳保用品',
  },
  { code: 'SKU-006', name: '联轴器', detail: '梅花型 25mm', price: 115, unit: '件', category: '机械配件' },
  {
    code: 'SKU-007',
    name: '气动控制阀',
    detail: 'DC24V / 4V210',
    price: 212,
    unit: '个',
    category: '机电设备',
  },
  {
    code: 'KIT-001',
    name: '工业控制组件',
    detail: '标准装配套件',
    price: 1680,
    unit: '套',
    category: '成品',
  },
]
const accounts: Record<string, { name: string; role: string; groups?: string[] }> = {
  admin: { name: '张遥', role: '租户管理员' },
  user_d: { name: '林悦', role: '综合业务员' },
  user_p: { name: '方舟', role: '采购员', groups: ['概览', '采购管理', '基础资料'] },
  user_w: { name: '田宇', role: '仓库员', groups: ['概览', '仓库管理', '基础资料'] },
  user_s: { name: '李清', role: '销售员', groups: ['概览', '销售管理', '基础资料'] },
  user_f: { name: '何欣', role: '财务人员', groups: ['概览', '财务管理', '报表中心', '基础资料'] },
}
export const mockAccounts = Object.entries(accounts).map(([username, value]) => ({
  username,
  label: `${value.name} · ${value.role}`,
}))
export const mockRoleOptions = Object.entries(accounts).map(([username, value]) => ({
  id: 'mock-role-' + username,
  name: value.role,
  enabled: true,
  grants: menuFor('enterprise')
    .filter((group) => !value.groups || value.groups.includes(group.label))
    .flatMap((group) =>
      group.pages
        .filter((page) => page.kind === 'document' && page.prefix)
        .flatMap((page) => ['page-' + page.key, 'button-' + page.key + '-approve']),
    ),
}))
const today = () => new Date().toISOString().slice(0, 10)
const day = (before: number) => new Date(Date.now() - before * 86400000).toISOString().slice(0, 10)
const states = ['待审批', '已审批', '执行中', '已完成', '已关闭']

export function mockIdentity(credentials: Credentials): Identity {
  const platform = credentials.scope === 'platform'
  const tenant = companies.find((c) => c.code === credentials.tenantCode)
  const account = accounts[credentials.username]
  if (
    credentials.password !== 'relay123' ||
    (platform ? credentials.username !== 'platform' : !tenant || !account)
  )
    throw new Error('账号或密码错误')
  const groups = menuFor(credentials.scope).filter(
    (group) => platform || !account.groups || account.groups.includes(group.label),
  )
  const pages = groups.flatMap((group) => group.pages)
  return {
    id: credentials.username,
    name: platform ? '平台运营' : account.name,
    username: credentials.username,
    scope: credentials.scope,
    tenantCode: platform ? '' : tenant!.code,
    tenantName: platform ? 'RELAY 平台' : tenant!.name,
    roles: [platform ? '系统管理员' : account.role],
    roleIds: platform ? [] : ['mock-role-' + credentials.username],
    menuKeys: pages.map((p) => p.key),
    permissions: pages.flatMap((p) => [
      `${p.key}:read`,
      `${p.key}:create`,
      `${p.key}:edit`,
      `${p.key}:export`,
      ...(p.kind === 'document' && p.prefix ? [`${p.key}:approve`] : []),
    ]),
    permissionVersion: 1,
  }
}

const data = new Map<string, Row[]>()
const drafts = new Map<string, Draft[]>()
const keyFor = (identity: Identity, key: string) => `${identity.scope}:${identity.tenantCode}:${key}`
const draftKey = (identity: Identity) => `${identity.tenantCode}:${identity.id}`
function record(id: string, code: string, name: string, detail: string, category: string): Row {
  return { id, code, name, detail, category, status: '已启用', updatedAt: today() }
}

function seed(page: PageDefinition, identity: Identity): Row[] {
  const { key, kind, prefix } = page
  const offset = identity.tenantCode === 'RELAY-SOUTH' ? 15 : 0
  if (kind === 'stock')
    return products.flatMap((p, i) =>
      warehouses.slice(0, (i % 2) + 1).map((warehouse, j) => {
        const onHand = 82 + i * 31 - j * 24 + offset,
          reserved = i * 4 + 9,
          frozen = (i % 3) * 2,
          incoming = (i % 2) * 80
        return {
          id: `${p.code}-${j}`,
          code: p.code,
          name: `${p.name} · ${p.detail}`,
          warehouse,
          onHand,
          reserved,
          frozen,
          available: onHand - reserved - frozen,
          incoming,
          atp: onHand - reserved - frozen + incoming,
          status: i === 1 ? '库存预警' : '库存正常',
        }
      }),
    )
  if (kind === 'document')
    return Array.from({ length: 27 }, (_, i) => {
      const product = products[i % products.length],
        quantity = 12 + i * 3 + offset
      return {
        id: `${key}-${i}`,
        code: `${prefix || 'DOC'}-${today().slice(2, 7).replace('-', '')}-${`${101 + i}`}`,
        date: day(i % 18),
        partner:
          page.group === '销售管理'
            ? customers[i % customers.length]
            : page.group === '仓库管理'
              ? warehouses[i % 4]
              : suppliers[i % suppliers.length],
        name: `${product.name} · ${product.detail}`,
        quantity,
        amount: quantity * product.price,
        applicant: ['林悦', '方舟', '田宇', '何欣', '李清'][i % 5],
        status: states[i % states.length],
        ...(prefix && states[i % states.length] === '待审批'
          ? {
              approvalStatus: 'PENDING',
              approvalRound: 1,
              approvalPlan: JSON.stringify(mockApprovalRule(identity.tenantCode, key)),
            }
          : {}),
        version: 1,
      }
    })
  if (key === 'master')
    return products.map((p, i) => ({
      ...record(`sku-${i}`, p.code, p.name, p.detail, p.category),
      price: p.price,
      unit: p.unit,
    }))
  if (key === 'tenants')
    return companies.map((c, i) =>
      record(String(i), c.code, c.name, '有效期至 2027-12-31', i ? '智能制造' : '供应链服务'),
    )
  if (key === 'menus')
    return menuFor('enterprise').flatMap((group, i) =>
      group.pages.map((p, j) =>
        record(`${i}-${j}`, p.key, p.title, `${p.endpoint || '/' + p.key}`, group.label),
      ),
    )
  const names: Record<string, string[]> = {
    providers: suppliers,
    customers,
    stores: warehouses,
    departments: ['采购部', '销售部', '仓储部', '财务部', '综合管理部'],
    employees: ['林悦', '方舟', '李清', '田宇', '何欣', '张遥'],
    supplierTypes: ['战略供应商', '一般供应商', '临时供应商'],
    clientTypes: ['重点客户', '一般客户', '经销客户'],
    measures: ['标准件计量', '箱件换算', '重量单位'],
    bankFiles: ['基本存款账户', '一般结算账户'],
    methods: ['银行转账', '现金结算', '银行承兑汇票', '扫码支付'],
    expenses: ['采购货款', '物流运费', '设备维护', '办公支出'],
    incomes: ['销售货款', '技术服务', '租赁收入'],
    access: ['租户管理员', '采购员', '采购主管', '仓库员', '财务人员', '销售员'],
    users: mockAccounts.map((a) => a.label),
    models: ['通用对话模型', '文本推理模型', '视频生成模型'],
    dictionary: ['行业类型', '结算方式', '单据状态', '计量单位'],
    numbering: ['请购单', '销售订单', '采购订单', '库存调拨单'],
    logs: ['登录工作台', '查询库存', '更新商品档案'],
    trail: ['创建租户', '更新公共字典', '配置模型'],
    monitor: ['网关服务', '采购服务', '库存服务'],
    knowledge: ['采购业务知识库', '商品资料知识库'],
    media: ['工业伺服电机推广视频', '精密滚珠丝杆介绍'],
    companyMail: ['采购服务邮箱'],
    settings: ['对话助手', '采购比价', '营销视频', '库存补货'],
    end: ['库存与总账勾稽', '应收与往来勾稽', '应付与往来勾稽'],
    opening: ['期初库存', '期初往来', '科目余额'],
  }
  if (kind === 'report')
    return products.map((p, i) => ({
      id: `report-${i}`,
      code: p.code,
      name: p.name,
      detail: p.detail,
      category: p.category,
      quantity: 100 + i * 12,
      amount: (100 + i * 12) * p.price,
      updatedAt: today(),
      status: '已汇总',
    }))
  return (names[key] || [page.title]).map((n, i) =>
    record(
      `${key}-${i}`,
      `${key.toUpperCase()}-${String(i + 1).padStart(3, '0')}`,
      n,
      '演示资料',
      page.title,
    ),
  )
}

function readDemo<T>(key: string, fallback: T): T {
  try {
    const value = localStorage.getItem(`relay-demo:${key}`)
    return value ? (JSON.parse(value) as T) : fallback
  } catch {
    return fallback
  }
}

function writeDemo<T>(key: string, value: T) {
  localStorage.setItem(`relay-demo:${key}`, JSON.stringify(value))
}

export function mockRows(page: PageDefinition, identity: Identity): Row[] {
  if (!identity.menuKeys.includes(page.key)) throw new Error('当前账号无权访问此页面')
  const key = keyFor(identity, page.key)
  const cached = data.get(key)
  const rows = readDemo(key, cached || seed(page, identity))
  if (!cached && page.kind === 'document' && page.prefix) writeDemo(key, rows)
  data.set(key, rows)
  return rows
}
export function mockList(page: PageDefinition, identity: Identity, query: ListQuery): PageResult<Row> {
  if (page.key === 'drafts') {
    const rows = mockDrafts(identity).map((d) => ({
      id: d.id,
      code: d.type,
      name: d.lines.map((l) => l.name).join('、'),
      date: d.date,
      partner: d.partner,
      quantity: d.lines.reduce((n, l) => n + l.quantity * l.factor, 0),
      amount: d.lines.reduce((n, l) => n + l.quantity * l.factor * l.price, 0),
      applicant: d.applicant,
      status: '草稿',
    }))
    return { list: rows, total: rows.length }
  }
  if (!identity.menuKeys.includes(page.key)) throw new Error('当前账号无权访问此页面')
  const source =
    page.key === 'todo'
      ? allPages
          .filter((p) => p.kind === 'document' && p.prefix && identity.menuKeys.includes(p.key))
          .flatMap((p) =>
            mockRows(p, identity)
              .filter((row) => approvalActions(row, p.key, identity).includes('approve'))
              .map((row) => ({ ...row, id: p.key + ':' + row.id, documentType: p.key, documentId: row.id })),
          )
      : mockRows(page, identity)
  const keyword = query.keyword.trim().toLowerCase()
  const rows = source.filter(
    (row) =>
      (!keyword || Object.values(row).some((value) => String(value).toLowerCase().includes(keyword))) &&
      (!query.status || row.status === query.status) &&
      (!query.approvalStatus || approvalStatusOf(row) === query.approvalStatus) &&
      (!query.warehouse || row.warehouse === query.warehouse),
  )
  const start = (query.pageNum - 1) * query.pageSize
  return { list: rows.slice(start, start + query.pageSize).map((r) => ({ ...r })), total: rows.length }
}
export function mockSave(page: PageDefinition, identity: Identity, row: Row): Row {
  const rows = mockRows(page, identity)
  const index = rows.findIndex((r) => r.id === row.id)
  const submitted =
    index < 0 && page.kind === 'document' && page.prefix && approvalStatusOf(row) === 'PENDING'
      ? submitMockApproval(row, page.key, identity)
      : row
  const saved = { ...submitted, updatedAt: today() }
  if (index >= 0) rows.splice(index, 1, saved)
  else rows.unshift(saved)
  writeDemo(keyFor(identity, page.key), rows)
  return saved
}
export function mockTransitionApproval(
  page: PageDefinition,
  identity: Identity,
  id: string,
  version: number,
  action: ApprovalAction,
  comment: string,
): Row {
  if (page.kind !== 'document' || !page.prefix) throw new Error('请选择业务单据')
  const row = mockRows(page, identity).find((item) => item.id === id)
  if (!row || Number(row.version || 0) !== version) throw new Error('单据状态已变化，请刷新后重试')
  return mockSave(page, identity, transitionMockApproval(row, page.key, identity, action, comment))
}
export function mockDrafts(identity: Identity) {
  const key = draftKey(identity)
  if (!drafts.has(key)) drafts.set(key, readDemo<Draft[]>(`drafts:${key}`, []))
  return drafts.get(key)!
}
export function mockSaveDraft(identity: Identity, draft: Draft) {
  const rows = mockDrafts(identity)
  const index = rows.findIndex((d) => d.id === draft.id)
  const saved = structuredClone(draft)
  if (index >= 0) rows.splice(index, 1, saved)
  else rows.unshift(saved)
  writeDemo(`drafts:${draftKey(identity)}`, rows)
  return saved
}
export function mockRemoveDraft(identity: Identity, id: string) {
  const rows = mockDrafts(identity)
  const index = rows.findIndex((d) => d.id === id)
  if (index >= 0) rows.splice(index, 1)
  writeDemo(`drafts:${draftKey(identity)}`, rows)
}
