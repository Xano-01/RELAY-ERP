import type { Identity, Row } from './types'

export const approvalDictionary = 'approval_status'
export const approvalStates = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'PENDING', label: '待审批' },
  { value: 'IN_REVIEW', label: '审批中' },
  { value: 'APPROVED', label: '已审批' },
  { value: 'REJECTED', label: '已驳回' },
  { value: 'WITHDRAWN', label: '已撤回' },
] as const

export type ApprovalStatus = (typeof approvalStates)[number]['value']
export type ApprovalAction = 'approve' | 'reject' | 'withdraw' | 'resubmit'

export interface ApprovalStage {
  name: string
  roleId?: string
  roleName?: string
}

export interface ApprovalPlan {
  version: number
  stages: ApprovalStage[]
}

export interface ApprovalEvent {
  round: number
  action: ApprovalAction | 'submit'
  stage?: number
  stageName?: string
  actorId: string
  actorName: string
  time: string
  comment: string
}

export const approvalText = (code: string) =>
  approvalStates.find((option) => option.value === code)?.label || code || '—'
export function approvalStatusOf(row: Row): string {
  if (row.approvalStatus) return String(row.approvalStatus)
  if (['执行中', '已完成'].includes(String(row.status))) return 'APPROVED'
  return approvalStates.find((option) => option.label === row.status)?.value || ''
}

// Payment requests demonstrate a two-stage workflow. Other document types start with one stage.
export function defaultApprovalPlan(pageKey: string): ApprovalPlan {
  return {
    version: 1,
    stages: pageKey === 'payReq' ? [{ name: '初审' }, { name: '复审' }] : [{ name: '审核' }],
  }
}

export function approvalPlanOf(row: Row, pageKey: string): ApprovalPlan {
  if (typeof row.approvalPlan === 'string') {
    return JSON.parse(row.approvalPlan) as ApprovalPlan
  }
  // Completed legacy records are historical; do not retroactively require more approvals.
  return approvalStatusOf(row) === 'APPROVED'
    ? { version: 1, stages: [{ name: '审核' }] }
    : defaultApprovalPlan(pageKey)
}

export function approvalEventsOf(row: Row): ApprovalEvent[] {
  return typeof row.approvalHistory === 'string' ? (JSON.parse(row.approvalHistory) as ApprovalEvent[]) : []
}

export function approvalProgress(row: Row, pageKey: string) {
  const plan = approvalPlanOf(row, pageKey)
  const round = Number(row.approvalRound || 1)
  const events = approvalEventsOf(row)
  const completedEvents = events.filter((event) => event.round === round && event.action === 'approve')
  const completed = approvalStatusOf(row) === 'APPROVED' ? plan.stages.length : completedEvents.length
  return { plan, round, events, completedEvents, completed, current: plan.stages[completed] }
}

export function approvalActions(row: Row, pageKey: string, identity: Identity): ApprovalAction[] {
  const status = approvalStatusOf(row)
  const owner = row.submittedById === identity.id
  if (!identity.menuKeys.includes(pageKey)) return []
  if (status === 'REJECTED' || status === 'WITHDRAWN') {
    return owner && identity.permissions.includes(`${pageKey}:create`) ? ['resubmit'] : []
  }
  if (status !== 'PENDING' && status !== 'IN_REVIEW') return []
  if (owner) return ['withdraw']
  const progress = approvalProgress(row, pageKey)
  if (
    !identity.permissions.includes(`${pageKey}:approve`) ||
    !progress.current ||
    (progress.current.roleId && !identity.roleIds?.includes(progress.current.roleId)) ||
    progress.completedEvents.some((event) => event.actorId === identity.id)
  )
    return []
  return ['approve', 'reject']
}
