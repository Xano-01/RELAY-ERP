import { approvalActions, approvalProgress, approvalText, defaultApprovalPlan } from '@/api/approval'
import type {
  ApprovalAction,
  ApprovalEvent,
  ApprovalPlan,
  ApprovalStage,
  ApprovalStatus,
} from '@/api/approval'
import type { Identity, Row } from '@/api/types'

const ruleKey = (tenantCode: string, pageKey: string) => `relay-demo:approval-rule:${tenantCode}:${pageKey}`

export function mockApprovalRule(tenantCode: string, pageKey: string): ApprovalPlan {
  const stored = localStorage.getItem(ruleKey(tenantCode, pageKey))
  return stored ? (JSON.parse(stored) as ApprovalPlan) : defaultApprovalPlan(pageKey)
}

export function publishMockApprovalRule(
  identity: Identity,
  pageKey: string,
  stages: ApprovalStage[],
): ApprovalPlan {
  if (identity.scope !== 'enterprise' || !identity.permissions.includes('flow:edit'))
    throw new Error('当前账号没有工作流配置权限')
  if (!stages.length || stages.length > 5 || stages.some((stage) => !stage.name.trim()))
    throw new Error('请配置 1 至 5 个有名称的审批节点')
  const plan = {
    version: mockApprovalRule(identity.tenantCode, pageKey).version + 1,
    stages: stages.map((stage) => ({ ...stage, name: stage.name.trim() })),
  }
  localStorage.setItem(ruleKey(identity.tenantCode, pageKey), JSON.stringify(plan))
  return plan
}

function event(
  identity: Identity,
  action: ApprovalEvent['action'],
  round: number,
  comment = '',
): ApprovalEvent {
  return {
    round,
    action,
    actorId: identity.id,
    actorName: identity.name,
    time: new Date().toISOString(),
    comment,
  }
}

export function submitMockApproval(row: Row, pageKey: string, identity: Identity): Row {
  return {
    ...row,
    submittedById: identity.id,
    approvalStatus: 'PENDING',
    approvalRound: 1,
    approvalPlan: JSON.stringify(mockApprovalRule(identity.tenantCode, pageKey)),
    approvalHistory: JSON.stringify([event(identity, 'submit', 1)]),
    version: 1,
  }
}

export function transitionMockApproval(
  row: Row,
  pageKey: string,
  identity: Identity,
  action: ApprovalAction,
  comment: string,
): Row {
  if (!approvalActions(row, pageKey, identity).includes(action))
    throw new Error('当前状态或审批权限不允许此操作，请刷新后查看')
  if (action === 'reject' && !comment.trim()) throw new Error('请填写驳回原因')
  const progress = approvalProgress(row, pageKey)
  let { plan, round } = progress
  let status: ApprovalStatus
  const record = event(identity, action, action === 'resubmit' ? round + 1 : round, comment.trim())
  if (action === 'approve' || action === 'reject') {
    record.stage = progress.completed + 1
    record.stageName = progress.current?.name
  }
  switch (action) {
    case 'approve':
      status = progress.completed + 1 === plan.stages.length ? 'APPROVED' : 'IN_REVIEW'
      break
    case 'reject':
      status = 'REJECTED'
      break
    case 'withdraw':
      status = 'WITHDRAWN'
      break
    case 'resubmit':
      status = 'PENDING'
      round++
      plan = mockApprovalRule(identity.tenantCode, pageKey)
      break
  }
  return {
    ...row,
    status: approvalText(status),
    approvalStatus: status,
    approvalRound: round,
    approvalPlan: JSON.stringify(plan),
    approvalHistory: JSON.stringify([...progress.events, record]),
    approvedBy: status === 'APPROVED' ? identity.name : undefined,
    approvedAt: status === 'APPROVED' ? record.time : undefined,
    version: Number(row.version || 0) + 1,
  }
}
