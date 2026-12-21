import { businessMock, isMock, request } from './http'
import type { Draft, Identity, ListQuery, PageDefinition, PageResult, Row } from './types'
import {
  mockList,
  mockSave,
  mockTransitionApproval,
  mockSaveDraft,
  mockRemoveDraft,
  mockDrafts,
  mockRoleOptions,
} from '@/mock/data'
import { mockApprovalRule, publishMockApprovalRule } from '@/mock/approval'
import type { ApprovalAction, ApprovalPlan, ApprovalStage } from './approval'
import type { Role } from './system'
import { tenantApi } from './tenants'

export async function listRecords(
  page: PageDefinition,
  identity: Identity,
  query: ListQuery,
): Promise<PageResult<Row>> {
  if (!isMock && page.key === 'tenants') {
    const keyword = query.keyword.toLowerCase().trim()
    const rows = (await tenantApi.list())
      .map((tenant) => ({
        id: tenant.code,
        code: tenant.code,
        name: tenant.name,
        status: !tenant.enabled ? '已停用' : tenant.expired ? '已逾期' : '已启用',
      }))
      .filter(
        (row) =>
          (!keyword || `${row.code} ${row.name}`.toLowerCase().includes(keyword)) &&
          (!query.status || row.status === query.status),
      )
    const start = (query.pageNum - 1) * query.pageSize
    return { list: rows.slice(start, start + query.pageSize), total: rows.length }
  }
  return businessMock
    ? mockList(page, identity, query)
    : request<PageResult<Row>>({ url: page.endpoint, params: query })
}
function withDocumentLock<T>(identity: Identity, pageKey: string, task: () => T): Promise<T> {
  return navigator.locks
    ? navigator.locks.request(`relay-documents:${identity.tenantCode}:${pageKey}`, task)
    : Promise.resolve(task())
}
function notifyApprovalChange() {
  window.dispatchEvent(new Event('relay-approval-changed'))
}
export const saveRecord = (page: PageDefinition, identity: Identity, row: Row) =>
  businessMock
    ? withDocumentLock(identity, page.key, () => mockSave(page, identity, row)).then((saved) => {
        if (page.kind === 'document' && page.prefix) notifyApprovalChange()
        return saved
      })
    : request<Row>({ url: page.endpoint, method: 'post', data: row })
export async function transitionApproval(
  page: PageDefinition,
  identity: Identity,
  id: string,
  version: number,
  action: ApprovalAction,
  comment = '',
): Promise<Row> {
  if (!businessMock) throw new Error('单据审核服务尚未接入')
  const saved = await withDocumentLock(identity, page.key, () =>
    mockTransitionApproval(page, identity, id, version, action, comment),
  )
  notifyApprovalChange()
  return saved
}
export const workflowRoleOptions = () =>
  isMock ? Promise.resolve(mockRoleOptions) : request<Role[]>({ url: '/workflow/role-options' })
export function getApprovalRule(identity: Identity, pageKey: string) {
  if (!businessMock) throw new Error('审批流程服务尚未接入')
  return mockApprovalRule(identity.tenantCode, pageKey)
}
export async function publishApprovalRule(
  identity: Identity,
  pageKey: string,
  stages: ApprovalStage[],
): Promise<ApprovalPlan> {
  if (!businessMock) throw new Error('审批流程服务尚未接入')
  const task = () => publishMockApprovalRule(identity, pageKey, stages)
  return navigator.locks
    ? navigator.locks.request(`relay-approval-rule:${identity.tenantCode}:${pageKey}`, task)
    : task()
}
export const listDrafts = (identity: Identity) =>
  businessMock ? Promise.resolve([...mockDrafts(identity)]) : request<Draft[]>({ url: '/drafts' })
export const saveDraft = (identity: Identity, draft: Draft) =>
  businessMock
    ? Promise.resolve(mockSaveDraft(identity, draft))
    : request<Draft>({ url: `/drafts/${draft.id}`, method: 'put', data: draft })
export const deleteDraft = (identity: Identity, id: string) =>
  businessMock
    ? Promise.resolve(mockRemoveDraft(identity, id))
    : request<void>({ url: `/drafts/${id}`, method: 'delete' })
