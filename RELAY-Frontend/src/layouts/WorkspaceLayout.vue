<script setup lang="ts">
import { isMdmKey } from '@/api/mdm'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useTenantDrafts } from '@/stores/tenantDrafts'
import { useTabsStore } from '@/stores/tabs'
import { pageByKey, pagePath } from '@/router/menu'
import { listRecords } from '@/api/records'
import { businessMock, isMock } from '@/api/http'
import Brand from '@/components/Brand.vue'
import AppIcon from '@/components/AppIcon.vue'
import AiPanel from '@/views/ai/AiPanel.vue'
const auth = useAuthStore(),
  tabs = useTabsStore(),
  route = useRoute(),
  router = useRouter()
const collapsed = ref(false),
  needle = ref(''),
  expanded = ref<string[]>([]),
  search = ref(''),
  aiOpen = ref(false),
  searchOpen = ref(false),
  refreshKey = ref(0)
const platform = computed(() => auth.identity?.scope === 'platform')
const tenantDrafts = useTenantDrafts()
const current = computed(() => String(route.meta.pageKey || route.params.type || auth.home))
const platformCatalog = computed(() => platform.value && current.value === 'menus')
const page = computed(() => auth.page(current.value))
const todoCount = ref(0)
let todoRequest = 0
async function loadTodoCount() {
  const identity = auth.identity
  const seq = ++todoRequest
  if (!businessMock || !identity || !auth.canAccess('todo')) {
    todoCount.value = 0
    return
  }
  try {
    const { total } = await listRecords(pageByKey.todo, identity, {
      keyword: '',
      status: '',
      pageNum: 1,
      pageSize: 1,
    })
    if (seq === todoRequest) todoCount.value = total
  } catch {
    if (seq === todoRequest) todoCount.value = 0
  }
}
function storageChanged(event: StorageEvent) {
  if (event.key?.startsWith(`relay-demo:enterprise:${auth.identity?.tenantCode}:`)) void loadTodoCount()
}
onMounted(() => {
  window.addEventListener('relay-approval-changed', loadTodoCount)
  window.addEventListener('storage', storageChanged)
})
onBeforeUnmount(() => {
  window.removeEventListener('relay-approval-changed', loadTodoCount)
  window.removeEventListener('storage', storageChanged)
})
const adminWorkspace = computed(() => !platform.value && auth.canAccess('access') && auth.can('access:edit'))
const visibleMenus = computed(() =>
  auth.menus
    .map((g) => ({
      ...g,
      pages: g.pages.filter(
        (p) =>
          !(adminWorkspace.value && p.key === 'home' && !needle.value && auth.menus.length > 1) &&
          (!needle.value ||
            `${g.label}${p.title}${p.key}`.toLowerCase().includes(needle.value.toLowerCase())),
      ),
    }))
    .filter((g) => g.pages.length),
)
const globalResults = computed(() =>
  auth.menus
    .flatMap((g) => g.pages)
    .filter((p) => `${p.group}${p.title}${p.key}`.toLowerCase().includes(search.value.toLowerCase()))
    .slice(0, 12),
)
watch(
  () => route.fullPath,
  () => {
    void loadTodoCount()
    if (platform.value) window.scrollTo(0, 0)
    const p = page.value
    if (p) {
      const group = current.value === 'home' && adminWorkspace.value ? auth.page('access').group : p.group
      if (!expanded.value.includes(group)) expanded.value.push(group)
      tabs.open({
        key: current.value,
        title: p.title,
        path: pagePath(current.value),
        pinned: current.value === auth.home,
      })
    }
    if (!auth.canAccess(current.value)) return
    document.title = `${route.name === 'createTenant' ? '开通公司租户' : route.name === 'compose' ? '新建' + p.title : p.title} · RELAY ERP`
  },
  { immediate: true },
)
watch(
  () => auth.identity,
  (identity) => {
    void loadTodoCount()
    if (!identity) {
      tenantDrafts.clear()
      tabs.clear()
      aiOpen.value = false
      void router.replace('/login')
      return
    }
    if (!isMock && !auth.can('home:assistant')) aiOpen.value = false
    tabs.retain(identity.menuKeys)
    for (const tab of tabs.tabs) {
      const item = auth.page(tab.key)
      if (item) tab.title = item.title
    }
    if (route.name === 'createTenant' && !auth.can('tenants:create')) void router.replace('/403')
    if (route.meta.pageKey && !auth.canAccess(String(route.meta.pageKey))) void router.replace('/403')
    if (route.name === 'compose' && !auth.can(`${String(route.params.type)}:create`))
      void router.replace('/403')
    if (page.value && !expanded.value.includes(page.value.group)) expanded.value.push(page.value.group)
  },
)
function toggleGroup(group: string) {
  expanded.value = expanded.value.includes(group)
    ? expanded.value.filter((g) => g !== group)
    : [...expanded.value, group]
}
function navigate(key: string) {
  router.push(pagePath(key))
  searchOpen.value = false
  search.value = ''
}
function closeTab(key: string) {
  const old = tabs.tabs.findIndex((t) => t.key === key)
  tabs.close(key)
  if (current.value === key) router.push(tabs.tabs[Math.max(old - 1, 0)]?.path || pagePath(auth.home))
}
async function signOut() {
  try {
    await auth.signOut()
  } catch {
    ElMessage.warning('远端退出状态待确认')
  } finally {
    tabs.clear()
    aiOpen.value = false
    await router.replace('/login')
  }
}
function handleUser(command: string) {
  if (command === 'logout') signOut()
  else if (command === 'profile')
    ElMessage.info(`${auth.identity?.tenantName} | ${auth.identity?.roles.join('、')}`)
}
function handleTabs(command: string) {
  if (command === 'refresh') refreshKey.value++
  if (command === 'closeOthers') tabs.closeOthers(current.value)
}
</script>
<template>
  <div class="workspace" :class="{ 'is-collapsed': collapsed }">
    <aside class="sidebar">
      <button class="brand-button" @click="navigate(auth.home)" aria-label="返回工作台"><Brand /></button>
      <div class="side-tenant" v-if="!collapsed && !platform">
        <div class="tenant-icon">
          <AppIcon name="building" />
        </div>
        <div>
          <strong>{{ auth.identity?.tenantName }}</strong><small>{{ auth.identity?.tenantCode }}</small>
        </div>
      </div>
      <div class="side-search" v-if="!collapsed && !platform">
        <el-input v-model="needle" placeholder="搜索菜单" clearable size="small"
          ><template #prefix><AppIcon name="Search" :size="15" /></template
        ></el-input>
      </div>
      <nav
        class="side-nav"
        :class="{ 'platform-nav': platform }"
        :aria-label="platform ? '系统管理' : '业务菜单'"
      >
        <h3 v-if="platform && !collapsed">系统管理</h3>
        <div v-for="group in visibleMenus" :key="group.label" class="menu-group">
          <button
            v-if="!platform && !collapsed"
            :class="[
              'menu-group-title',
              {
                current:
                  group.label === page?.group ||
                  (current === 'home' && adminWorkspace && group.pages.some((p) => p.key === 'access')),
              },
            ]"
            :aria-expanded="expanded.includes(group.label) || !!needle"
            @click="toggleGroup(group.label)"
          >
            <AppIcon :name="group.icon" /><span>{{ group.label }}</span
            ><b class="side-count">{{ group.pages.length }}</b
            ><AppIcon
              :name="expanded.includes(group.label) || needle ? 'ArrowDown' : 'ArrowRight'"
              :size="13"
            />
          </button>
          <div
            v-show="platform || collapsed || expanded.includes(group.label) || needle"
            class="menu-children"
            :class="{ nested: !platform && !collapsed }"
          >
            <button
              v-for="item in group.pages"
              :key="item.key"
              :class="['menu-item', { selected: current === item.key }]"
              :title="item.title"
              :aria-current="current === item.key ? 'page' : undefined"
              @click="navigate(item.key)"
            >
              <AppIcon :name="item.icon" :size="17" /><span v-if="!collapsed">{{ item.title }}</span
              ><span v-if="item.key === 'tenantDrafts' && !collapsed" class="menu-badge">{{
                tenantDrafts.drafts.length
              }}</span
              ><span v-if="item.key === 'todo' && !collapsed" class="menu-badge">{{ todoCount }}</span>
            </button>
          </div>
        </div>
      </nav>
      <button class="sidebar-bottom" @click="collapsed = !collapsed">
        <AppIcon :name="collapsed ? 'Expand' : 'Fold'" /><span v-if="!collapsed">收起菜单</span>
      </button>
    </aside>
    <section class="workspace-main">
      <header class="topbar">
        <div class="top-left">
          <button class="icon-button" @click="collapsed = !collapsed" aria-label="折叠菜单">
            <AppIcon name="Fold" />
          </button>
          <strong v-if="platformCatalog">平台管理</strong>
          <div v-else class="breadcrumb">
            {{ platform ? '系统管理' : page?.group || 'RELAY' }}
            <AppIcon name="ArrowRight" :size="13" /><strong>{{
              route.name === 'createTenant'
                ? '开通公司租户'
                : route.name === 'compose'
                  ? '制单'
                  : page?.title || route.meta.title
            }}</strong>
          </div>
        </div>
        <div class="top-right">
          <button v-if="!platformCatalog" class="global-search" @click="searchOpen = true">
            <AppIcon name="Search" :size="17" /><span>搜索功能、单据</span><kbd>⌕</kbd>
          </button>
          <button
            v-if="auth.identity?.scope === 'enterprise' && (isMock || auth.can('home:assistant'))"
            class="ai-trigger"
            @click="aiOpen = true"
          >
            <AppIcon name="MagicStick" /> AI 助手
          </button>
          <button
            v-if="auth.canAccess('todo')"
            class="icon-button notification"
            @click="navigate('todo')"
            aria-label="待办事项"
          >
            <AppIcon name="Bell" :size="20" /><i v-if="todoCount" />
          </button>
          <el-dropdown trigger="click" @command="handleUser"
            ><button class="user-menu">
              <span class="avatar">{{ auth.identity?.name.slice(-1) }}</span><span class="user-info"
                ><b>{{ auth.identity?.name }}</b
                ><small v-if="!platformCatalog || auth.identity?.name !== auth.identity?.roles[0]">{{
                  auth.identity?.roles[0]
                }}</small></span
              ><AppIcon name="ArrowDown" :size="12" /></button
            ><template #dropdown
              ><el-dropdown-menu
                ><el-dropdown-item command="profile">个人信息</el-dropdown-item
                ><el-dropdown-item command="logout" divided>退出登录</el-dropdown-item></el-dropdown-menu
              ></template
            ></el-dropdown
          >
        </div>
      </header>
      <div v-if="!platformCatalog" class="tabbar">
        <div class="tabs-scroll">
          <div v-for="tab in tabs.tabs" :key="tab.key" :class="['page-tab', { active: tab.key === current }]">
            <button @click="router.push(tab.path)">{{ tab.title }}</button><button
              v-if="!tab.pinned"
              class="tab-close"
              :aria-label="'关闭' + tab.title"
              @click="closeTab(tab.key)"
            >
              ×
            </button>
          </div>
        </div>
        <span
          v-if="
            businessMock &&
            !isMdmKey(current) &&
            (isMock ||
              (!platform
                ? !['access', 'users'].includes(current)
                : ['models', 'monitor', 'trail'].includes(current)))
          "
          class="mock-label"
          ><i /> 业务样例数据</span
        ><el-dropdown @command="handleTabs"
          ><button class="icon-button" aria-label="页签操作"><AppIcon name="MoreFilled" /></button
          ><template #dropdown
            ><el-dropdown-menu
              ><el-dropdown-item command="refresh">刷新当前页</el-dropdown-item
              ><el-dropdown-item command="closeOthers">关闭其他页签</el-dropdown-item></el-dropdown-menu
            ></template
          ></el-dropdown
        >
      </div>
      <main class="main-content"><router-view :key="`${route.path}:${refreshKey}`" /></main>
    </section>
    <el-dialog v-model="searchOpen" title="全局搜索" width="min(540px, 90vw)"
      ><el-input v-model="search" placeholder="输入功能名称" clearable />
      <div class="search-results">
        <button v-for="item in globalResults" :key="item.key" @click="navigate(item.key)">
          <AppIcon :name="item.icon" /><span>{{ item.title }}</span
          ><small>{{ item.group }}</small
          ><AppIcon name="ArrowRight" /></button
        ><el-empty v-if="!globalResults.length" description="未匹配到功能" :image-size="60" /></div
    ></el-dialog>
    <el-drawer v-model="aiOpen" title="RELAY AI 助手" size="min(440px, 100vw)" destroy-on-close
      ><AiPanel
    /></el-drawer>
  </div>
</template>
<style scoped>
.side-count {
  font-size: 12px;
  color: #8595af;
  font-weight: 600;
}
.menu-group-title {
  transition:
    background 0.15s,
    color 0.15s;
  min-height: 40px;
}
.menu-group-title.current,
.menu-group-title[aria-expanded='true'] {
  background: #f2f6ff;
  color: #235bef;
}
.menu-item {
  transition:
    background 0.15s,
    color 0.15s;
}
@media (min-width: 981px) {
  .nested {
    margin: 6px 0 8px 14px;
    border-left: 1px solid #e1e9f7;
    padding-left: 3px;
  }
  .nested .menu-item {
    padding-left: 14px;
    position: relative;
  }
  .nested .menu-item.selected {
    background: #e5eeff;
  }
  .nested .menu-item.selected::before {
    content: '';
    position: absolute;
    left: 0;
    top: 10px;
    bottom: 10px;
    background: #275ffe;
    width: 3px;
    border-radius: 2px;
  }
}
</style>
