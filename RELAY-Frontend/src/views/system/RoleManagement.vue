<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { roleApi, type Role, type Resource, type Account } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'

const auth = useAuthStore()
const route = useRoute()
const mode = computed(() => (route.meta.pageKey === 'users' ? 'accounts' : 'roles'))
const writable = computed(() => auth.can(mode.value === 'roles' ? 'access:edit' : 'users:edit'))
const canCreate = computed(() => auth.can(mode.value === 'roles' ? 'access:edit' : 'users:create'))
const canDeleteAccount = computed(() => auth.can('users:delete'))
const canResetPassword = computed(() => auth.can('users:resetPassword'))
const adminId = computed(() => auth.identity?.tenantCode + '-admin')
const roles = ref<Role[]>([]),
  accounts = ref<Account[]>([]),
  resources = ref<Resource[]>([])
const roleDialog = ref(false),
  accountDialog = ref(false),
  reading = ref(false),
  busy = ref(false),
  saving = ref(false)
const role = ref<Role>({ id: '', name: '', enabled: true, grants: [] })
const account = ref<Account>({ id: '', name: '', username: '', enabled: true, roleIds: [] })
const password = ref(''),
  keyword = ref(''),
  copied = ref(false)
const me = computed(() => accounts.value.find((a) => a.id === auth.identity?.id))
const isReserved = (r: Role) => r.id === adminId.value
const fixedRole = (r: Role) => isReserved(r) || me.value?.roleIds.includes(r.id)
const protectedUser = (u: Account) => u.roleIds.includes(adminId.value) || u.id === auth.identity?.id
const pages = computed(() => resources.value.filter((r) => r.type === 'PAGE'))
const actions = computed(() => resources.value.filter((r) => r.type === 'BUTTON'))
const assistant = computed(() => actions.value.find((r) => r.permissionCode === 'home:assistant'))
const currentKeys = computed(() => new Set([...pages.value, ...actions.value].map((r) => r.key)))
const allowed = (r: Resource) => !r.permissionCode || auth.can(r.permissionCode)
const granted = (r: Role) => r.grants.filter((k) => currentKeys.value.has(k))
const limits = (keys: string[]) =>
  pages.value.filter((p) => keys.includes(p.key)).length +
  ' 个菜单 · ' +
  actions.value.filter((a) => keys.includes(a.key)).length +
  ' 项操作'
const activeAccounts = computed(() => accounts.value.filter((u) => u.enabled))
const activeRoles = computed(() => roles.value.filter((r) => r.enabled))
const assignedRoles = (u: Account) => roles.value.filter((r) => u.roleIds.includes(r.id))
const accessOf = (u: Account) => [
  ...new Set(
    assignedRoles(u)
      .filter((r) => r.enabled)
      .flatMap(granted),
  ),
]
const linked = (r: Role) => accounts.value.filter((u) => u.roleIds.includes(r.id))
const accountKeyword = ref('')
const accountStatus = ref<'all' | 'enabled' | 'disabled'>('all')
const filteredAccounts = computed(() => {
  const query = accountKeyword.value.trim().toLowerCase()
  return accounts.value.filter(
    (user) =>
      (accountStatus.value === 'all' || user.enabled === (accountStatus.value === 'enabled')) &&
      [user.name, user.username, ...assignedRoles(user).map((role) => role.name)].some((value) =>
        value.toLowerCase().includes(query),
      ),
  )
})
function exportAccounts() {
  const escapeCell = (value: string) => {
    const safe = /^[=+\-@\t\r]/.test(value) ? "'" + value : value
    return '"' + safe.replaceAll('"', '""') + '"'
  }
  const rows = filteredAccounts.value.map((user) => [
    user.name,
    user.username,
    user.enabled ? '已启用' : '已停用',
    assignedRoles(user)
      .map((role) => role.name)
      .join('、'),
    user.enabled ? limits(accessOf(user)) : '—',
  ])
  const content = [
    '姓名,登录账号,状态,关联角色,有效权限',
    ...rows.map((row) => row.map(escapeCell).join(',')),
  ]
  const url = URL.createObjectURL(
    new Blob(['\ufeff' + content.join('\r\n')], { type: 'text/csv;charset=utf-8' }),
  )
  const link = document.createElement('a')
  link.href = url
  link.download = '账号管理.csv'
  link.click()
  URL.revokeObjectURL(url)
}
const stats = computed(() => [
  {
    icon: 'people',
    title: '启用角色',
    n: activeRoles.value.length,
    hint: auth.identity?.tenantName,
    tone: 'blue',
  },
  {
    icon: 'building',
    title: '启用账号',
    n: activeAccounts.value.length,
    hint: '本公司有效账号',
    tone: 'green',
  },
  { icon: 'home', title: '可授权菜单', n: pages.value.length, hint: '按业务模块分组', tone: 'purple' },
  {
    icon: 'alert',
    title: '未授权账号',
    n: activeAccounts.value.filter((u) => !pages.value.some((p) => accessOf(u).includes(p.key))).length,
    hint: '当前无可用菜单',
    tone: 'orange',
  },
])
const selected = computed(() => new Set(role.value.grants))
const groupPermissions = computed(() => {
  const groups = new Map<string, Resource[]>()
  for (const page of pages.value) {
    if (!allowed(page)) continue
    const items = groups.get(page.parentKey) || []
    if (page.key !== 'page-home') items.push(page)
    items.push(...actions.value.filter((action) => action.parentKey === page.key && allowed(action)))
    groups.set(page.parentKey, items)
  }
  return groups
})
function groupState(key: string) {
  const items = groupPermissions.value.get(key) || []
  const checked = items.filter((item) => selected.value.has(item.key)).length
  return {
    all: items.length > 0 && checked === items.length,
    partial: checked > 0 && checked < items.length,
    disabled: !items.length,
  }
}
function toggleGroup(key: string) {
  if (reading.value) return
  const items = groupPermissions.value.get(key) || []
  const keys = new Set(role.value.grants)
  const remove = groupState(key).all
  for (const item of items) {
    if (remove) keys.delete(item.key)
    else {
      keys.add(item.key)
      if (item.type === 'BUTTON') keys.add(item.parentKey)
    }
  }
  keys.add('page-home')
  role.value.grants = [...keys]
}
const grouped = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  const match = (r: Resource) =>
    [r.title, r.key, r.permissionCode, r.routeKey].some((s) => s?.toLowerCase().includes(q))
  return resources.value
    .filter((r) => r.type === 'DIRECTORY')
    .map((dir) => ({
      dir,
      rows: pages.value
        .filter((p) => p.parentKey === dir.key && (!reading.value || selected.value.has(p.key)))
        .map((p) => {
          const ops = actions.value.filter(
            (a) =>
              a.parentKey === p.key &&
              a.key !== assistant.value?.key &&
              (!reading.value || selected.value.has(a.key)),
          )
          const whole = match(dir) || match(p)
          return { p, ops: whole ? ops : ops.filter(match), show: whole || ops.some(match) }
        })
        .filter((r) => r.show),
    }))
    .filter((g) => g.rows.length)
})
function check(r: Resource, on: boolean) {
  if (reading.value || !allowed(r) || r.key === 'page-home') return
  const keys = new Set(role.value.grants)
  if (on) {
    keys.add(r.key)
    if (r.type === 'BUTTON') keys.add(r.parentKey)
  } else {
    keys.delete(r.key)
    if (r.type === 'PAGE')
      actions.value.filter((a) => a.parentKey === r.key).forEach((a) => keys.delete(a.key))
  }
  keys.add('page-home')
  role.value.grants = [...keys]
}
function notify(error: unknown) {
  ElMessage.error(error instanceof Error ? error.message : '操作失败')
}
async function load() {
  busy.value = true
  try {
    const [rs, us, items] = await Promise.all([roleApi.roles(), roleApi.accounts(), roleApi.resources()])
    roles.value = rs
    accounts.value = us
    resources.value = items
  } catch (e) {
    notify(e)
  } finally {
    busy.value = false
  }
}
function openRole(source?: Role, action: 'edit' | 'copy' | 'view' = 'edit') {
  reading.value = action === 'view'
  copied.value = action === 'copy'
  keyword.value = ''
  role.value = source
    ? {
        id: copied.value ? '' : source.id,
        name: source.name + (copied.value ? ' · 副本' : ''),
        enabled: copied.value ? true : source.enabled,
        grants: granted(source),
      }
    : { id: '', name: '', enabled: true, grants: ['page-home'] }
  roleDialog.value = true
}
function openAccount(source?: Account) {
  if (source ? !writable.value : !canCreate.value) return
  password.value = ''
  account.value = source
    ? { ...source, roleIds: [...source.roleIds] }
    : { id: '', name: '', username: '', enabled: true, roleIds: [] }
  accountDialog.value = true
}
async function commit(row: Role | Account, kind: 'role' | 'user', toggle = false) {
  if (saving.value || !(row.id ? writable.value : canCreate.value)) return
  if (!row.name.trim()) return ElMessage.warning('请填写名称')
  if (
    'username' in row &&
    !row.id &&
    (!/^[A-Za-z0-9_.-]{3,64}$/.test(row.username) || password.value.length < 8)
  )
    return ElMessage.warning('请输入有效登录账号和至少 8 位初始密码')
  if (toggle)
    try {
      await ElMessageBox.confirm(
        '确认' + (row.enabled ? '停用' : '启用') + '「' + row.name + '」？关联权限会随之更新。',
        '确认状态变更',
        { type: 'warning' },
      )
    } catch {
      return
    }
  saving.value = true
  try {
    const enabled = toggle ? !row.enabled : row.enabled
    if ('grants' in row)
      await roleApi.saveRole({ id: row.id, name: row.name.trim(), enabled, resourceKeys: granted(row) })
    else await roleApi.saveAccount({ ...row, enabled, password: row.id ? undefined : password.value })
    roleDialog.value = accountDialog.value = false
    ElMessage.success(kind === 'role' ? '角色授权已保存' : '账号授权已保存')
    await load()
  } catch (e) {
    notify(e)
  } finally {
    saving.value = false
  }
}
async function manageAccount(row: Account, action: 'delete' | 'reset') {
  if (
    saving.value ||
    protectedUser(row) ||
    !(action === 'delete' ? canDeleteAccount.value : canResetPassword.value)
  )
    return
  try {
    await ElMessageBox.confirm(
      action === 'delete'
        ? `确认删除账号「${row.name}（${row.username}）」？删除后账号将无法登录，历史记录仍会保留。`
        : `确认将账号「${row.name}（${row.username}）」的密码重置为 12345678？已有会话将失效。`,
      action === 'delete' ? '删除账号' : '重置密码',
      { type: 'warning', confirmButtonText: '确认', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  if (saving.value) return
  saving.value = true
  try {
    if (action === 'delete') await roleApi.deleteAccount(row.id)
    else await roleApi.resetAccountPassword(row.id)
    ElMessage.success(action === 'delete' ? '账号已删除' : '密码已重置为 12345678')
    await load()
  } catch (error) {
    notify(error)
  } finally {
    saving.value = false
  }
}
watch(
  () => auth.identity?.tenantCode,
  () => {
    roleDialog.value = accountDialog.value = false
  },
)
onMounted(load)
</script>
<template>
  <div class="stack access-page" v-loading="busy">
    <div class="page-heading">
      <h1>{{ mode === 'roles' ? '角色与权限' : '账号管理' }}</h1>
      <div class="heading-actions">
        <el-button v-if="mode === 'accounts' && auth.can('users:export')" @click="exportAccounts"
          ><AppIcon name="Download" :size="16" />导出</el-button
        >
        <el-button
          v-if="canCreate"
          type="primary"
          class="create"
          @click="mode === 'roles' ? openRole() : openAccount()"
          ><AppIcon name="Plus" :size="17" />{{ mode === 'roles' ? '新建角色' : '新建账号' }}</el-button
        >
      </div>
    </div>
    <div v-if="mode === 'roles'" class="access-metrics">
      <div v-for="s in stats" :key="s.title" class="panel figure" :class="s.tone">
        <div>
          <span><AppIcon :name="s.icon" :size="18" /></span>{{ s.title }}
        </div>
        <b>{{ s.n }}</b><small>{{ s.hint }}</small>
      </div>
    </div>
    <section class="panel">
      <div class="panel-heading">
        <h2>{{ mode === 'roles' ? '租户角色' : '租户账号' }}</h2>
        <div v-if="mode === 'accounts'" class="account-filters">
          <el-input v-model="accountKeyword" clearable placeholder="搜索姓名、账号或角色"
            ><template #prefix><AppIcon name="search" :size="15" /></template
          ></el-input>
          <el-select v-model="accountStatus" aria-label="筛选账号状态">
            <el-option label="全部状态" value="all" />
            <el-option label="已启用" value="enabled" />
            <el-option label="已停用" value="disabled" />
          </el-select>
          <el-button @click="load"><AppIcon name="reset" :size="15" />刷新</el-button>
        </div>
      </div>
      <el-table v-if="mode === 'roles'" :data="roles" row-key="id" empty-text="暂无角色">
        <el-table-column label="角色名称" min-width="170"
          ><template #default="{ row }"
            ><b>{{ row.name }}</b
            ><small :title="row.id">{{
              isReserved(row) ? '保留管理员' : row.id.slice(0, 10)
            }}</small></template
          ></el-table-column
        >
        <el-table-column label="状态" min-width="124"
          ><template #default="{ row }"
            ><span class="state" :class="{ off: !row.enabled }">{{
              row.enabled ? '已启用' : '已停用'
            }}</span></template
          ></el-table-column
        >
        <el-table-column label="关联账号" min-width="102"
          ><template #default="{ row }"
            ><el-tooltip
              :disabled="!linked(row).length"
              :content="
                linked(row)
                  .map((u) => u.name)
                  .join('、')
              "
              ><span>{{ linked(row).length }}</span></el-tooltip
            ></template
          ></el-table-column
        >
        <el-table-column label="授权范围" min-width="180"
          ><template #default="{ row }">{{ limits(row.grants) }}</template></el-table-column
        >
        <el-table-column label="明细" width="116"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="openRole(row, 'view')">查看权限</el-button></template
          ></el-table-column
        >
        <el-table-column v-if="writable" label="操作" align="right" width="221"
          ><template #default="{ row }">
            <el-button v-if="!fixedRole(row)" link type="primary" @click="openRole(row)">编辑授权</el-button>
            <el-button link type="primary" @click="openRole(row, 'copy')">复制</el-button>
            <el-button
              v-if="!fixedRole(row)"
              link
              type="primary"
              :disabled="saving"
              @click="commit(row, 'role', true)"
              >{{ row.enabled ? '停用' : '启用' }}</el-button
            >
          </template></el-table-column
        ></el-table
      >
      <el-table v-else :data="filteredAccounts" row-key="id" empty-text="暂无账号">
        <el-table-column label="姓名 / 登录账号" min-width="160"
          ><template #default="{ row }"
            ><b>{{ row.name }}</b
            ><small>{{ row.username }}</small></template
          ></el-table-column
        >
        <el-table-column label="状态" width="124"
          ><template #default="{ row }"
            ><span class="state" :class="{ off: !row.enabled }">{{
              row.enabled ? '已启用' : '已停用'
            }}</span></template
          ></el-table-column
        >
        <el-table-column label="关联角色" min-width="210"
          ><template #default="{ row }">
            <el-tag v-for="r in assignedRoles(row)" :key="r.id" :type="r.enabled ? 'primary' : 'info'"
              >{{ r.name }}{{ r.enabled ? '' : ' · 停用' }}</el-tag
            ><span v-if="!row.roleIds.length">未分配角色</span></template
          ></el-table-column
        >
        <el-table-column label="有效权限" min-width="180"
          ><template #default="{ row }">{{
            row.enabled ? limits(accessOf(row)) : '—'
          }}</template></el-table-column
        >
        <el-table-column
          v-if="writable || canDeleteAccount || canResetPassword"
          label="操作"
          align="right"
          width="310"
          ><template #default="{ row }">
            <small v-if="protectedUser(row)">{{
              row.id === auth.identity?.id ? '当前账号' : '保留管理员'
            }}</small>
            <template v-else
              ><el-button v-if="writable" link type="primary" @click="openAccount(row)">编辑授权</el-button
              ><el-button
                v-if="writable"
                link
                type="primary"
                :disabled="saving"
                @click="commit(row, 'user', true)"
                >{{ row.enabled ? '停用' : '启用' }}</el-button
              >
              <el-button
                v-if="canResetPassword"
                link
                type="primary"
                :disabled="saving"
                @click="manageAccount(row, 'reset')"
                >重置密码</el-button
              >
              <el-button
                v-if="canDeleteAccount"
                link
                type="danger"
                :disabled="saving"
                @click="manageAccount(row, 'delete')"
                >删除</el-button
              >
            </template>
          </template></el-table-column
        ></el-table
      >
    </section>
    <el-dialog
      v-model="roleDialog"
      destroy-on-close
      width="min(840px,94vw)"
      class="access-dialog"
      modal-class="access-mask"
      :close-on-click-modal="false"
    >
      <template #header
        ><h2>{{ reading ? '查看权限' : copied ? '复制角色' : role.id ? '编辑角色授权' : '新建角色' }}</h2>
        <small
          >{{ auth.identity?.tenantName }} ·
          {{
            reading
              ? role.name + ' · ' + limits(role.grants)
              : '点击目录图标可全选或取消，勾选操作时自动选择所属菜单'
          }}</small
        ></template
      >
      <div class="role-scroll">
        <div class="access-fields">
          <label
            >角色名称<el-input
              v-model="role.name"
              maxlength="100"
              placeholder="请输入角色名称"
              :disabled="reading"
          /></label>
          <label
            >状态<el-select v-model="role.enabled" :disabled="reading"
              ><el-option label="启用" :value="true" /><el-option label="停用" :value="false" /></el-select
          ></label>
        </div>
        <div class="grant-box">
          <div class="grant-head">
            <h3>菜单与操作权限</h3>
            <el-checkbox
              v-if="assistant"
              :model-value="selected.has(assistant.key)"
              :disabled="reading || !allowed(assistant)"
              @change="assistant && check(assistant, !!$event)"
              >使用 AI 助手</el-checkbox
            >
          </div>
          <div class="grant-filter">
            <el-input v-model="keyword" clearable placeholder="查找页面、按钮或权限标识" />
          </div>
          <div v-for="g in grouped" :key="g.dir.key">
            <div class="domain">
              <AppIcon v-if="reading" name="folder" :size="14" />
              <button
                v-else
                type="button"
                class="domain-icon"
                :class="{ 'all-selected': groupState(g.dir.key).all }"
                :disabled="groupState(g.dir.key).disabled"
                :aria-label="(groupState(g.dir.key).all ? '取消全选' : '全选') + g.dir.title"
                :aria-pressed="groupState(g.dir.key).partial ? 'mixed' : groupState(g.dir.key).all"
                :title="(groupState(g.dir.key).all ? '取消全选' : '全选') + g.dir.title"
                @click="toggleGroup(g.dir.key)"
              >
                <AppIcon name="folder" :size="14" />
              </button>
              {{ g.dir.title }}
            </div>
            <div v-for="{ p, ops } in g.rows" :key="p.key" class="grant-row">
              <el-checkbox
                :model-value="selected.has(p.key)"
                :disabled="reading || p.key === 'page-home' || !allowed(p)"
                :title="p.permissionCode"
                @change="check(p, !!$event)"
                >{{ p.title }}</el-checkbox
              >
              <div class="grant-actions">
                <el-checkbox
                  v-for="a in ops"
                  :key="a.key"
                  :model-value="selected.has(a.key)"
                  :disabled="reading || !allowed(a)"
                  :title="a.permissionCode"
                  @change="check(a, !!$event)"
                  >{{ a.title }}</el-checkbox
                >
              </div>
            </div>
          </div>
          <el-empty v-if="!grouped.length" :image-size="62" description="没有匹配的权限" />
        </div>
      </div>
      <template #footer
        ><el-button @click="roleDialog = false">{{ reading ? '关闭' : '取消' }}</el-button
        ><el-button v-if="!reading" type="primary" :loading="saving" @click="commit(role, 'role')"
          >保存授权</el-button
        ></template
      >
    </el-dialog>
    <el-dialog
      v-model="accountDialog"
      destroy-on-close
      width="min(660px,94vw)"
      class="access-dialog"
      modal-class="access-mask"
      :close-on-click-modal="false"
      @closed="password = ''"
    >
      <template #header
        ><h2>{{ account.id ? '编辑账号授权' : '新建账号' }}</h2>
        <small>{{ auth.identity?.tenantName }} · 多个角色的有效权限合并生效</small></template
      >
      <div class="role-scroll">
        <div class="access-fields">
          <label>姓名<el-input v-model="account.name" maxlength="128" placeholder="请输入姓名" /></label>
          <label
            >登录账号<el-input
              v-model="account.username"
              :disabled="!!account.id"
              maxlength="64"
              placeholder="3 至 64 位字母、数字等"
          /></label>
          <label v-if="!account.id"
            >初始密码<el-input
              v-model="password"
              type="password"
              show-password
              autocomplete="new-password"
              placeholder="至少 8 位"
          /></label>
          <label
            >状态<el-select v-model="account.enabled"
              ><el-option label="启用" :value="true" /><el-option label="停用" :value="false" /></el-select
          ></label>
        </div>
        <h3>分配角色</h3>
        <el-checkbox-group class="grant-actions account-roles" v-model="account.roleIds"
          ><el-checkbox
            v-for="r in roles.filter((r) => !isReserved(r))"
            :key="r.id"
            :value="r.id"
            :disabled="!r.enabled && !account.roleIds.includes(r.id)"
            >{{ r.name }}{{ r.enabled ? '' : '（已停用）' }}</el-checkbox
          ></el-checkbox-group
        >
        <small v-if="!accessOf(account).length">当前没有可用菜单，请为账号分配启用中的角色。</small>
      </div>
      <template #footer
        ><el-button @click="accountDialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="commit(account, 'user')"
          >保存授权</el-button
        ></template
      >
    </el-dialog>
  </div>
</template>
<style scoped>
:global(.el-overlay.access-mask) {
  background: rgba(29, 50, 94, 0.34);
  backdrop-filter: blur(3px);
}
.create :deep(svg) {
  margin-right: 7px;
}
.account-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.account-filters > .el-input {
  width: 230px;
}
.account-filters > .el-select {
  width: 120px;
}
.access-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}
.figure {
  padding: 18px 20px;
}
.figure > div {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  font-weight: 600;
  color: #415575;
}
.figure > div span {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: #eaf1ff;
  color: #2657ff;
}
.figure.blue {
  border-color: #baceff;
}
.figure.green > div span {
  color: #00a88d;
  background: #def8f1;
}
.figure.purple > div span {
  color: #8059ed;
  background: #f1ecff;
}
.figure.orange > div span {
  color: #f07818;
  background: #fff1df;
}
.figure b {
  display: block;
  font-size: 28px;
  line-height: 1.25;
  margin: 10px 0 6px;
}
small,
.access-page :deep(.cell small) {
  display: block;
  color: #7283a4;
  font-size: 12px;
  line-height: 1.5;
}
.access-page :deep(.el-table .cell) {
  padding: 0 20px;
}
.access-page :deep(.el-table td.el-table__cell) {
  padding: 13px 0;
}
.access-page :deep(.cell b) {
  color: #122442;
}
.access-page :deep(.cell .el-tag) {
  margin: 3px;
}
.state {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: #e0f8f2;
  color: #009780;
  padding: 2px 9px;
  border-radius: 6px;
  font-weight: 600;
  font-size: 12px;
  white-space: nowrap;
  flex-shrink: 0;
}
.state:before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
  flex-shrink: 0;
}
.state.off {
  color: #74839a;
  background: #eef2f8;
}
:global(.el-dialog.access-dialog) {
  padding: 0;
  border-radius: 15px;
  margin: 4vh auto;
  overflow: hidden;
}
:global(.access-dialog .el-dialog__header) {
  padding: 20px 24px;
  border-bottom: 1px solid #e4ebf5;
}
:global(.access-dialog .el-dialog__headerbtn) {
  top: 17px;
  right: 12px;
}
:global(.access-dialog .el-dialog__footer) {
  padding: 16px 24px;
  border-top: 1px solid #e4ebf5;
}
:global(.access-dialog h2) {
  font-size: 18px;
  margin: 0 0 5px;
}
.role-scroll {
  max-height: calc(92vh - 164px);
  overflow: auto;
  padding: 20px 24px;
  color: #172741;
}
.access-fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-bottom: 16px;
}
.access-fields label {
  display: grid;
  gap: 8px;
  font-weight: 600;
  min-width: 0;
}
.access-fields :deep(.el-input__wrapper),
.access-fields :deep(.el-select__wrapper) {
  min-height: 40px;
}
.grant-box {
  border: 1px solid #e0e8f4;
  border-radius: 10px;
  overflow: hidden;
}
.grant-head,
.domain {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 11px 15px;
}
.grant-head {
  justify-content: space-between;
  min-height: 52px;
}
.role-scroll h3 {
  font-size: 15px;
  margin: 0;
}
.grant-filter {
  padding: 0 10px 10px;
}
.domain {
  background: #f3f6fc;
  color: #556886;
  font-size: 12px;
  font-weight: 600;
}
.domain-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 14px;
  height: 14px;
  padding: 0;
  color: inherit;
  background: transparent;
  border: 0;
  cursor: pointer;
}
.domain-icon:hover:not(:disabled),
.domain-icon.all-selected {
  color: var(--blue);
}
.domain-icon:disabled {
  cursor: default;
}
.grant-row {
  display: grid;
  grid-template-columns: 174px minmax(0, 1fr);
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-bottom: 1px solid #edf1f8;
}
.grant-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
}
.role-scroll :deep(.el-checkbox) {
  padding: 0 7px;
  margin: 0;
  border-radius: 6px;
  min-height: 30px;
  height: auto;
}
.grant-row > .el-checkbox {
  font-weight: 600;
  color: #192b47;
}
.role-scroll :deep(.el-checkbox.is-checked) {
  background: #eef4ff;
  color: #2657ff;
}
.role-scroll :deep(.el-checkbox.is-checked .el-checkbox__label) {
  color: #2657ff;
}
.role-scroll :deep(.el-checkbox__label) {
  white-space: normal;
  line-height: 1.5;
  font-size: 13px;
}
.account-roles {
  margin: 12px 0;
  padding: 12px;
  border-radius: 8px;
  border: 1px solid #e0e8f4;
}
@media (max-width: 940px) {
  .access-metrics {
    grid-template-columns: 1fr 1fr;
    gap: 10px;
  }
}
@media (max-width: 620px) {
  .figure {
    padding: 12px;
  }
  .figure > div {
    gap: 4px;
    font-size: 12px;
  }
  .grant-row,
  .access-fields {
    grid-template-columns: 1fr;
  }
  .role-scroll {
    padding: 12px;
  }
  .panel-heading {
    flex-wrap: wrap;
    gap: 6px;
  }
}
</style>
