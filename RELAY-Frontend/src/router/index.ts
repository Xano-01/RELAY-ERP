import { createRouter, createWebHashHistory } from 'vue-router'
import { allPages, pageByKey } from './menu'
import { useAuthStore } from '@/stores/auth'
import { isMock, ensureFreshSession } from '@/api/http'
import { ElMessage } from 'element-plus'
import { isMdmKey } from '@/api/mdm'

const components = {
  dashboard: () => import('@/views/portal/Dashboard.vue'),
  stock: () => import('@/views/business/RecordList.vue'),
  document: () => import('@/views/business/RecordList.vue'),
  master: () => import('@/views/business/RecordList.vue'),
  report: () => import('@/views/business/RecordList.vue'),
  readonly: () => import('@/views/business/RecordList.vue'),
  drafts: () => import('@/views/business/DraftList.vue'),
  workflow: () => import('@/views/workflow/Designer.vue'),
}
const systemComponents: Record<string, () => Promise<unknown>> = {
  tenants: () => import('@/views/system/TenantList.vue'),
  tenantDrafts: () => import('@/views/system/TenantDraftList.vue'),
  menus: () => import('@/views/system/MenuManagement.vue'),
  dictionary: () => import('@/views/system/DictionaryManagement.vue'),
  access: () => import('@/views/system/RoleManagement.vue'),
  users: () => import('@/views/system/RoleManagement.vue'),
}
const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('@/views/portal/Login.vue') },
    {
      path: '/',
      component: () => import('@/layouts/WorkspaceLayout.vue'),
      children: [
        { path: '', redirect: '/home' },
        ...allPages.map((page) => ({
          path: page.key,
          name: page.key,
          component:
            page.key === 'attributes'
              ? () => import('@/views/mdm/AttributeManagement.vue')
              : isMdmKey(page.key)
                ? () => import('@/views/mdm/MasterDataPage.vue')
                : !isMock && systemComponents[page.key]
                  ? systemComponents[page.key]
                  : components[page.kind],
          meta: { pageKey: page.key, title: page.title },
        })),
        {
          path: 'tenants/new/:draftId?',
          name: 'createTenant',
          component: () => import('@/views/system/TenantCreate.vue'),
          meta: { pageKey: 'tenants', title: '开通公司租户' },
        },
        {
          path: 'document/:type/:draftId?',
          name: 'compose',
          component: () => import('@/views/business/DocumentForm.vue'),
          meta: { title: '制单' },
        },
        {
          path: '403',
          name: 'forbidden',
          component: () => import('@/views/portal/StatusPage.vue'),
          meta: { title: '无访问权限', status: 403 },
        },
        {
          path: ':pathMatch(.*)*',
          name: 'not-found',
          component: () => import('@/views/portal/StatusPage.vue'),
          meta: { title: '页面不存在', status: 404 },
        },
      ],
    },
  ],
})
router.beforeEach(async (to) => {
  const auth = useAuthStore()
  await auth.initialize()
  if (to.name === 'login') return auth.identity ? `/${auth.home}` : true
  if (!auth.identity) return { name: 'login' }
  try {
    await ensureFreshSession()
  } catch (error) {
    if (!auth.identity) return { name: 'login' }
    ElMessage.error(error instanceof Error ? error.message : '登录状态检查失败')
    return false
  }
  if (to.path === '/home' && auth.home === 'overview') return '/overview'
  const key = to.meta.pageKey as string | undefined
  if (
    to.name === 'createTenant' &&
    (isMock || auth.identity.scope !== 'platform' || !auth.can('tenants:create'))
  )
    return '/403'
  if (key && !auth.canAccess(key)) return '/403'
  if (
    to.name === 'compose' &&
    (!pageByKey[String(to.params.type)] || !auth.can(`${String(to.params.type)}:create`))
  )
    return '/403'
  return true
})
export default router
