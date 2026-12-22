<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  catalogApi,
  type Resource,
  type ResourceCatalog,
  type ResourceType,
  type TenantOption,
  type Publication,
} from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import IconPicker from '@/components/IconPicker.vue'
import AppIcon from '@/components/AppIcon.vue'
import DeleteContextMenu from '@/components/DeleteContextMenu.vue'

const auth = useAuthStore(),
  data = ref<ResourceCatalog>(),
  keyword = ref(''),
  busy = ref(false),
  saving = ref(false),
  dialog = ref(false)
const form = ref<Resource>({
  key: '',
  parentKey: '',
  realm: 'enterprise',
  type: 'DIRECTORY',
  title: '',
  icon: 'folder',
  sortOrder: 0,
  enabled: true,
  version: 0,
})
const tenants = ref<TenantOption[]>([])
const publishMode = ref<Publication>('NONE')
const selectedTenants = ref<string[]>([])
const touched = ref(false)
const caption = computed(() => ({ DIRECTORY: '目录', PAGE: '页面', BUTTON: '按钮' })[form.value.type])
const writable = computed(() => auth.can('menus:edit'))
const resources = computed(() => data.value?.resources || [])
const resourceTypes: Record<ResourceType, string> = {
  DIRECTORY: '菜单目录',
  PAGE: '业务页面',
  BUTTON: '操作按钮',
}
const parentOptions = computed(() =>
  resources.value.filter(
    (resource) =>
      resource.realm === form.value.realm &&
      resource.type === (form.value.type === 'PAGE' ? 'DIRECTORY' : 'PAGE'),
  ),
)
const routeOptions = computed(
  () =>
    data.value?.registeredRoutes.filter(
      (route) =>
        route.realm === form.value.realm &&
        (!resources.value.some((resource) => resource.routeKey === route.key) ||
          route.key === form.value.routeKey),
    ) || [],
)
const selectedKey = ref('')
const contextMenu = ref<InstanceType<typeof DeleteContextMenu>>()
const contextResource = ref<Resource>()
const deleting = ref(false)
const expanded = ref<string[]>([])
const selected = computed(() => resources.value.find((r) => r.key === selectedKey.value))
const byKey = computed(() => new Map(resources.value.map((r) => [r.key, r])))
const childrenOf = (key: string) => resources.value.filter((r) => r.parentKey === key)
const directories = computed(() =>
  childrenOf('').sort((a, b) => Number(a.realm === 'platform') - Number(b.realm === 'platform')),
)
const pages = computed(() => resources.value.filter((r) => r.type === 'PAGE'))
const buttons = computed(() => resources.value.filter((r) => r.type === 'BUTTON'))
const descendants = computed(() => childrenOf(selectedKey.value))
const parent = computed(() => byKey.value.get(selected.value?.parentKey || ''))
const query = computed(() => keyword.value.trim().toLowerCase())
const assignments = computed(() => data.value?.assignments || [])
function matches(row: Resource) {
  return [row.title, row.key, row.permissionCode, row.routeKey, row.routeKey ? '#/' + row.routeKey : ''].some(
    (s) => s?.toLowerCase().includes(query.value),
  )
}
const tree = computed(() =>
  directories.value
    .map((dir) => {
      const openAll = matches(dir)
      const children = childrenOf(dir.key).filter(
        (page) => openAll || matches(page) || childrenOf(page.key).some(matches),
      )
      return { dir, children, open: !!query.value || expanded.value.includes(dir.key) }
    })
    .filter((g) => g.children.length || matches(g.dir)),
)
const allExpanded = computed(() => directories.value.every((r) => expanded.value.includes(r.key)))
const visibleChildren = computed(() =>
  !query.value || !selected.value || matches(selected.value)
    ? descendants.value
    : descendants.value.filter((r) => matches(r) || childrenOf(r.key).some(matches)),
)
const scopeEntries = computed(() => assignments.value.filter((a) => a.resourceKey === selectedKey.value))
const audience = (key: string) =>
  Array.from(new Set(assignments.value.filter((a) => a.resourceKey === key).map((a) => a.tenantCode)))
function scopeOf(r: Resource): Publication {
  return (
    data.value?.publication?.[r.key] ||
    (protectedResource(r) || r.type === 'DIRECTORY' ? 'ALL' : audience(r.key).length ? 'SELECTED' : 'NONE')
  )
}
function inParent(r: Resource, code: string): boolean {
  const parent = byKey.value.get(r.parentKey)
  if (!parent) return true
  return (scopeOf(parent) === 'ALL' || audience(parent.key).includes(code)) && inParent(parent, code)
}
function scopeLabel(r: Resource) {
  if (r.realm === 'platform') return '仅平台'
  const mode = scopeOf(r)
  if (mode === 'DEFAULT') return '开通默认 · 现有 ' + audience(r.key).length + ' 家'
  return mode === 'ALL'
    ? '全部公司'
    : mode === 'NONE'
      ? '未发布'
      : '指定公司 · ' + audience(r.key).length + ' 家'
}
function initScope(r: Resource) {
  touched.value = false
  publishMode.value = scopeOf(r)
  selectedTenants.value = r.key ? audience(r.key) : []
}

const roles = computed(() =>
  scopeEntries.value.filter((a) => a.roleName && selected.value && inParent(selected.value, a.tenantCode)),
)
const pathLabel = (r: Resource) => (r.routeKey ? '#/' + r.routeKey : '—')
function enabled(r: Resource): boolean {
  const up = byKey.value.get(r.parentKey)
  return r.enabled && (!up || enabled(up))
}
function protectedResource(r: Resource) {
  return (
    [
      'page-overview',
      'page-menus',
      'button-menus-edit',
      'page-access',
      'button-access-edit',
      'page-home',
    ].includes(r.key) ||
    (r.type === 'DIRECTORY' &&
      childrenOf(r.key).some((c) => ['overview', 'menus', 'access', 'home'].includes(c.routeKey || '')))
  )
}
function showContext(event: MouseEvent, resource: Resource) {
  if (!writable.value) return
  contextResource.value = resource
  contextMenu.value?.open(
    event,
    protectedResource(resource)
      ? '系统必需资源不可删除'
      : childrenOf(resource.key).length
        ? '请先移除下级资源'
        : '',
  )
}
function rowContext(resource: Resource, _column: unknown, event: MouseEvent) {
  event.preventDefault()
  showContext(event, resource)
}
async function removeResource() {
  const resource = contextResource.value
  if (!resource || deleting.value || protectedResource(resource) || childrenOf(resource.key).length) return
  try {
    await ElMessageBox.confirm(`删除「${resource.title}」？相关菜单与角色授权将被移除。`, '确认删除', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  deleting.value = true
  try {
    await catalogApi.remove(resource.key, resource.version)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    notify(error)
  } finally {
    deleting.value = false
  }
}
function canScope(r: Resource) {
  return r.realm === 'enterprise' && !protectedResource(r)
}
function source(r: Resource) {
  return data.value?.builtins?.includes(r.key) ? '系统内置' : '平台新增'
}
function focusRow(r: Resource) {
  selectedKey.value = r.key
  let par = byKey.value.get(r.parentKey)
  if (par?.type === 'PAGE') par = byKey.value.get(par.parentKey)
  if (par && !expanded.value.includes(par.key)) expanded.value.push(par.key)
}
function toggleDir(dir: Resource) {
  focusRow(dir)
  expanded.value = expanded.value.includes(dir.key)
    ? expanded.value.filter((k) => k !== dir.key)
    : [...expanded.value, dir.key]
}
function initial() {
  const target = resources.value.find((r) => r.routeKey === 'master') || directories.value[0]
  if (target) focusRow(target)
}
function find() {
  if (!query.value) {
    if (selected.value) focusRow(selected.value)
    return
  }
  const r = [...directories.value, ...pages.value, ...buttons.value].find(matches)
  if (r) focusRow(r.type === 'BUTTON' ? byKey.value.get(r.parentKey) || r : r)
}
function newItem(type: ResourceType) {
  const cur = selected.value
  if (type === 'DIRECTORY') return create()
  const page = cur?.type === 'PAGE' ? cur : cur?.type === 'BUTTON' ? parent.value : undefined
  const dir = cur?.type === 'DIRECTORY' ? cur : byKey.value.get(page?.parentKey || '')
  const owner =
    type === 'PAGE' ? dir || directories.value[0] : page || childrenOf(dir?.key || '')[0] || pages.value[0]
  if (owner) create(owner)
  else ElMessage.info(type === 'PAGE' ? '请先新建目录' : '请先新建页面')
}
const bindExisting = ref('')
const noFreeRoute = computed(
  () => form.value.type === 'PAGE' && !form.value.key && !routeOptions.value.length,
)
function relocate() {
  const existing = byKey.value.get(bindExisting.value)
  if (!existing) return
  const dest = form.value.parentKey
  edit(existing)
  form.value.parentKey = dest
}
const lockedParent = (r: Resource) =>
  !!r.parentKey && !!byKey.value.get(r.parentKey) && !enabled(byKey.value.get(r.parentKey)!)
function notify(error: unknown) {
  ElMessage.error(error instanceof Error ? error.message : '操作失败')
}
async function load() {
  busy.value = true
  try {
    const [catalog, companies] = await Promise.all([catalogApi.resources(), catalogApi.tenants()])
    data.value = catalog
    tenants.value = companies
    if (!selected.value) initial()
    if (query.value) find()
  } catch (error) {
    notify(error)
  } finally {
    busy.value = false
  }
}
function create(parent?: Resource) {
  bindExisting.value = ''
  form.value = {
    key: '',
    parentKey: parent?.key || '',
    realm: parent?.realm || selected.value?.realm || 'enterprise',
    type: parent?.type === 'DIRECTORY' ? 'PAGE' : parent?.type === 'PAGE' ? 'BUTTON' : 'DIRECTORY',
    title: '',
    icon: parent?.type === 'PAGE' ? 'plus' : parent ? 'book' : 'folder',
    sortOrder: Math.max(-10, ...childrenOf(parent?.key || '').map((r) => r.sortOrder)) + 10,
    enabled: true,
    version: 0,
  }
  initScope(form.value)
  dialog.value = true
}
function edit(resource: Resource) {
  const { key, parentKey, realm, type, title, routeKey, permissionCode, icon, sortOrder, enabled, version } =
    resource
  form.value = {
    key,
    parentKey,
    realm,
    type,
    title,
    routeKey,
    permissionCode,
    icon,
    sortOrder,
    enabled,
    version,
  }
  initScope(form.value)
  dialog.value = true
}

function changeRoute(route: string) {
  form.value.permissionCode = `${route}:read`
  const registered = routeOptions.value.find((r) => r.key === route)
  if (!form.value.title && registered) form.value.title = registered.title
}
async function save() {
  if (form.value.type !== 'DIRECTORY' && !form.value.parentKey) {
    ElMessage.warning('请选择上级节点')
    return
  }
  if (form.value.type === 'PAGE' && !form.value.routeKey) {
    ElMessage.warning('请选择注册页面')
    return
  }
  if (form.value.type === 'BUTTON' && !form.value.permissionCode?.trim()) {
    ElMessage.warning('请填写按钮权限标识')
    return
  }
  if (!form.value.title.trim()) {
    ElMessage.warning('请填写资源名称')
    return
  }
  if (canScope(form.value) && publishMode.value === 'SELECTED' && !selectedTenants.value.length) {
    ElMessage.warning('请至少选择一家公司')
    return
  }
  saving.value = true
  try {
    if (form.value.type === 'DIRECTORY') {
      form.value.parentKey = ''
      form.value.routeKey = undefined
      form.value.permissionCode = undefined
    }
    if (form.value.type === 'BUTTON') form.value.routeKey = undefined
    const updateScope = canScope(form.value) && (!form.value.key || touched.value)
    const saved = await catalogApi.save({
      ...form.value,
      title: form.value.title.trim(),
      publication: updateScope ? publishMode.value : undefined,
      tenantCodes: updateScope && publishMode.value === 'SELECTED' ? selectedTenants.value : undefined,
    })
    dialog.value = false
    ElMessage.success('菜单资源已保存')
    keyword.value = ''
    await load()
    focusRow(saved)
  } catch (error) {
    notify(error)
  } finally {
    saving.value = false
  }
}
async function toggle(resource: Resource) {
  try {
    await ElMessageBox.confirm(
      `${resource.enabled ? '停用' : '启用'}「${resource.title}」？目录或页面变更将影响其下级权限。`,
      '确认资源状态',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await catalogApi.save({ ...resource, enabled: !resource.enabled })
    ElMessage.success('资源状态已更新')
    await load()
  } catch (error) {
    notify(error)
  }
}
onMounted(load)
</script>
<template>
  <div class="stack catalog" v-loading="busy">
    <div class="page-heading">
      <h1>菜单管理</h1>
      <div class="heading-actions">
        <template v-if="writable">
          <el-button @click="newItem('DIRECTORY')"><AppIcon name="folder" />新建目录</el-button>
          <el-button @click="newItem('PAGE')"><AppIcon name="Plus" />新建页面</el-button>
          <el-button type="primary" @click="newItem('BUTTON')"><AppIcon name="Plus" />新建按钮</el-button>
        </template>
      </div>
    </div>
    <section class="panel banner">
      <span class="mark"><AppIcon name="route" :size="25" /></span>
      <div class="intro">
        <h2>平台菜单库</h2>
        <small>系统管理员发布页面与按钮，租户管理员按角色分配已开放的权限。</small>
      </div>
      <div class="counts">
        <div>
          <b>{{ directories.length }}</b>目录
        </div>
        <div>
          <b>{{ pages.length }}</b>页面
        </div>
        <div>
          <b>{{ buttons.length }}</b>按钮
        </div>
      </div>
    </section>
    <div class="catalog-grid">
      <section class="panel tree">
        <div class="panel-heading">
          <h2>菜单结构</h2>
          <el-button
            text
            type="primary"
            :disabled="!!query"
            @click="expanded = allExpanded ? [] : directories.map((d) => d.key)"
            >{{ allExpanded ? '全部折叠' : '全部展开' }}</el-button
          >
        </div>
        <div class="tree-tools">
          <el-input
            v-model="keyword"
            placeholder="搜索名称、路径或权限标识"
            clearable
            @input="find"
            @clear="find"
            ><template #prefix><AppIcon name="Search" :size="15" /></template
          ></el-input>
        </div>
        <div class="branches" aria-label="资源目录">
          <div v-for="{ dir, children, open } in tree" :key="dir.key">
            <button
              class="node dir"
              :class="{ active: dir.key === selectedKey, muted: !enabled(dir) }"
              :aria-expanded="open"
              @click="toggleDir(dir)"
              @contextmenu.prevent="showContext($event, dir)"
            >
              <AppIcon :name="open ? 'ArrowDown' : 'ArrowRight'" :size="13" /><AppIcon
                :name="dir.icon"
                :size="17"
              /><span>{{ dir.title }}</span>
            </button>
            <div v-if="open" class="leaves">
              <button
                v-for="p in children"
                :key="p.key"
                class="node"
                :class="{ active: p.key === selectedKey || parent?.key === p.key, muted: !enabled(p) }"
                @click="focusRow(p)"
                @contextmenu.prevent="showContext($event, p)"
              >
                <AppIcon :name="p.icon" :size="16" /><span>{{ p.title }}</span
                ><small>{{ childrenOf(p.key).length }}</small>
              </button>
            </div>
          </div>
          <el-empty v-if="!tree.length" :image-size="65" description="没有匹配的资源" />
        </div>
      </section>
      <div v-if="selected && tree.length" class="stack details">
        <section class="panel">
          <div class="panel-heading">
            <h2>
              <span class="mark"><AppIcon :name="selected.icon" /></span>{{ selected.title
              }}<span :class="['status', { on: enabled(selected) }]">{{
                enabled(selected) ? '已启用' : selected.enabled ? '上级停用' : '已停用'
              }}</span>
            </h2>
            <div>
              <el-button v-if="parent" link type="primary" @click="focusRow(parent)">上一级</el-button>
              <template v-if="writable">
                <el-button link type="primary" @click="edit(selected)">编辑</el-button>
                <el-button
                  v-if="!protectedResource(selected)"
                  link
                  type="primary"
                  :disabled="lockedParent(selected)"
                  @click="toggle(selected)"
                  >{{ selected.enabled ? '停用' : '启用' }}</el-button
                >
              </template>
            </div>
          </div>
          <dl>
            <div>
              <dt>资源类型</dt>
              <dd>{{ resourceTypes[selected.type] }}</dd>
            </div>
            <div>
              <dt>权限标识</dt>
              <dd>{{ selected.permissionCode || selected.key }}</dd>
            </div>
            <div>
              <dt>上级节点</dt>
              <dd>{{ parent?.title || '顶级目录' }}</dd>
            </div>
            <div>
              <dt>排序</dt>
              <dd>{{ selected.sortOrder }}</dd>
            </div>
            <div>
              <dt>来源</dt>
              <dd>{{ source(selected) }}</dd>
            </div>
            <div>
              <dt>发布范围</dt>
              <dd>
                {{ scopeLabel(selected) }}
                <el-button v-if="writable && canScope(selected)" link type="primary" @click="edit(selected)"
                  >设置</el-button
                >
              </dd>
            </div>
            <div v-if="selected.type === 'PAGE'">
              <dt>页面路径</dt>
              <dd>{{ pathLabel(selected) }}</dd>
            </div>
          </dl>
        </section>
        <section v-if="selected.type !== 'BUTTON'" class="panel">
          <div class="panel-heading">
            <h2>
              {{ selected.type === 'DIRECTORY' ? '下级页面' : '按钮与操作权限' }} ·
              {{ visibleChildren.length }}
            </h2>
            <el-button v-if="writable" :disabled="!enabled(selected)" @click="create(selected)"
              ><AppIcon name="Plus" :size="16" />添加{{
                selected.type === 'DIRECTORY' ? '页面' : '按钮'
              }}</el-button
            >
          </div>
          <el-table
            :data="visibleChildren"
            row-key="key"
            empty-text="暂无下级资源"
            @row-contextmenu="rowContext"
          >
            <el-table-column label="名称" min-width="136"
              ><template #default="{ row }"
                ><button class="name-link" @click="focusRow(row)">
                  <AppIcon :name="row.icon" :size="16" />{{ row.title }}
                </button></template
              ></el-table-column
            >
            <el-table-column label="权限标识" min-width="142"
              ><template #default="{ row }"
                ><code>{{ row.permissionCode }}</code></template
              ></el-table-column
            >
            <el-table-column label="类型" width="100"
              ><template #default="{ row }">{{
                row.type === 'PAGE' ? '业务页面' : source(row) === '系统内置' ? '内置操作' : '新增操作'
              }}</template></el-table-column
            >
            <el-table-column label="状态" width="96"
              ><template #default="{ row }"
                ><span :class="['status', { on: enabled(row) }]">{{
                  enabled(row) ? '已启用' : row.enabled ? '上级停用' : '已停用'
                }}</span></template
              ></el-table-column
            >
            <el-table-column v-if="writable" label="操作" align="right" width="126"
              ><template #default="{ row }">
                <el-button link type="primary" @click="edit(row)">编辑</el-button>

                <el-button
                  v-if="!protectedResource(row)"
                  link
                  type="primary"
                  :disabled="lockedParent(row)"
                  @click="toggle(row)"
                  >{{ row.enabled ? '停用' : '启用' }}</el-button
                >
              </template></el-table-column
            >
          </el-table>
        </section>
        <section class="panel roles">
          <div class="panel-heading">
            <h2>角色授权</h2>
            <small>授权版本 {{ data?.permissionVersion }}</small>
          </div>
          <div v-if="selected.realm === 'platform'">系统管理员</div>
          <div v-else-if="selected.type === 'DIRECTORY'">选择下级页面或按钮查看企业与角色。</div>
          <div v-else>
            <small v-if="!enabled(selected)">当前资源已停用，以下授权暂不生效。</small>
            <span v-for="a in roles" :key="a.tenantCode + '-' + a.roleName" class="role"
              >{{ a.tenantName }} · {{ a.roleName }}</span
            >
            <span v-if="!roles.length">{{
              scopeEntries.length ? '已开放，尚无角色授权' : '尚未向企业开放'
            }}</span>
          </div>
        </section>
      </div>
      <section v-else class="panel"><el-empty description="选择左侧资源查看详情" /></section>
    </div>
    <DeleteContextMenu ref="contextMenu" @remove="removeResource" />
    <el-dialog
      v-model="dialog"
      destroy-on-close
      class="publish-dialog"
      width="min(840px,94vw)"
      :close-on-click-modal="false"
    >
      <template #header
        ><h2>{{ form.key ? '编辑' : '新建' }}{{ caption }}</h2>
        <small>平台菜单库</small></template
      >
      <el-form label-position="top" class="publish-form" @submit.prevent>
        <el-form-item class="wide" v-if="!form.key && form.type === 'DIRECTORY'" label="目录归属">
          <el-radio-group v-model="form.realm"
            ><el-radio value="enterprise">企业菜单</el-radio
            ><el-radio value="platform">平台管理</el-radio></el-radio-group
          >
        </el-form-item>
        <template v-if="!noFreeRoute">
          <el-form-item :label="caption + '名称'"
            ><el-input v-model="form.title" maxlength="120" :placeholder="'请输入' + caption + '名称'"
          /></el-form-item>
          <el-form-item label="权限标识">
            <el-input
              v-if="form.type === 'BUTTON'"
              v-model="form.permissionCode"
              :disabled="!!form.key"
              :placeholder="(byKey.get(form.parentKey)?.routeKey || '页面标识') + ':操作'"
            />
            <el-input
              v-else
              :model-value="form.permissionCode || form.key"
              placeholder="保存时自动生成"
              disabled
            />
          </el-form-item>
        </template>
        <el-form-item
          v-if="form.type !== 'DIRECTORY'"
          :label="form.type === 'PAGE' ? '上级目录' : '上级页面'"
          :class="{ wide: noFreeRoute }"
        >
          <el-select v-model="form.parentKey" filterable :disabled="!!form.key && form.type === 'BUTTON'">
            <el-option
              v-for="r in parentOptions"
              :key="r.key"
              :value="r.key"
              :label="r.title + ' · ' + r.key"
              :disabled="!enabled(r)"
            /> </el-select
        ></el-form-item>
        <el-form-item
          v-if="noFreeRoute"
          class="wide"
          label="所有注册页面均已绑定，可选择已有页面移至上面的目录"
        >
          <el-select v-model="bindExisting" filterable @change="relocate" placeholder="选择待移动的页面">
            <el-option
              v-for="r in pages.filter((p) => p.realm === form.realm && p.parentKey !== form.parentKey)"
              :key="r.key"
              :label="r.title + ' · ' + r.routeKey"
              :value="r.key" /></el-select
        ></el-form-item>
        <template v-else>
          <el-form-item label="显示顺序"
            ><el-input-number v-model="form.sortOrder" :controls="false" :min="0" :max="99999" :precision="0"
          /></el-form-item>
          <el-form-item label="图标"><IconPicker v-model="form.icon" /></el-form-item>
          <div class="icon-sample" :class="{ wide: form.type === 'DIRECTORY' }">
            <span class="mark"><AppIcon :name="form.icon" /></span>图标预览
          </div>
          <el-form-item v-if="form.type === 'PAGE'" label="页面路径" class="wide">
            <el-input v-if="form.key" :model-value="'/' + form.routeKey" disabled />
            <el-select
              v-else
              v-model="form.routeKey"
              filterable
              @change="changeRoute"
              placeholder="请选择注册页面"
              ><el-option
                v-for="r in routeOptions"
                :key="r.key"
                :label="r.title + ' · /' + r.key"
                :value="r.key"
            /></el-select>
          </el-form-item>
          <el-form-item label="发布范围">
            <el-select
              v-if="form.realm === 'enterprise'"
              v-model="publishMode"
              :disabled="!canScope(form)"
              @change="touched = true"
            >
              <el-option
                v-if="scopeOf(form) === 'DEFAULT'"
                label="沿用开通默认范围"
                value="DEFAULT"
                disabled />
              <el-option label="全部公司" value="ALL" /><el-option
                label="指定公司"
                value="SELECTED" /><el-option label="未发布" value="NONE"
            /></el-select>
            <el-input v-else model-value="仅限系统管理员" disabled />
          </el-form-item>
          <el-form-item label="资源状态">
            <el-select v-model="form.enabled" :disabled="protectedResource(form)"
              ><el-option label="启用" :value="true" /><el-option label="停用" :value="false"
            /></el-select>
          </el-form-item>
          <el-form-item
            v-if="form.realm === 'enterprise' && publishMode === 'SELECTED'"
            class="wide"
            label="指定公司"
          >
            <el-select
              v-model="selectedTenants"
              filterable
              multiple
              collapse-tags
              collapse-tags-tooltip
              :max-collapse-tags="4"
              @change="touched = true"
              placeholder="搜索公司名称或编码"
            >
              <el-option
                v-for="t in tenants"
                :key="t.code"
                :value="t.code"
                :label="t.name + ' · ' + t.code"
                :disabled="!inParent(form, t.code) && !selectedTenants.includes(t.code)"
              /> </el-select
          ></el-form-item>
          <div class="wide publish-note">
            <AppIcon name="shield" :size="16" /><span
              >权限标识保存后固定。{{
                form.realm === 'platform'
                  ? '平台资源仅供系统管理员使用。'
                  : form.type === 'DIRECTORY'
                    ? '目录限制下级资源可见范围，页面及按钮仍需单独发布。'
                    : publishMode === 'ALL'
                      ? '全部公司包含以后新开的公司，实际权限受上级范围限制。'
                      : publishMode === 'DEFAULT'
                        ? '保留已有公司的范围，新开公司默认获得该资源。'
                        : publishMode === 'NONE'
                          ? '未发布的资源不会出现在企业可授权清单中。'
                          : '仅所选公司可获得此资源，实际权限受上级范围限制。'
              }}</span
            >
          </div>
        </template>
      </el-form>
      <template #footer
        ><el-button @click="dialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" :disabled="noFreeRoute" @click="save"
          >保存{{ caption }}</el-button
        ></template
      >
    </el-dialog>
  </div>
</template>
<style scoped>
.publish-form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  max-height: calc(90vh - 174px);
  overflow: auto;
  padding: 22px 24px;
}
.wide {
  grid-column: 1/-1;
}
.publish-form :deep(.el-form-item) {
  margin: 0;
}
.publish-form :deep(.el-form-item__label) {
  font-weight: 600;
  color: #1a2c4b;
}
.publish-form :deep(.el-input__wrapper),
.publish-form :deep(.el-select__wrapper) {
  min-height: 40px;
}
.publish-form :deep(.el-input-number),
.publish-form :deep(.icon-field) {
  width: 100%;
}
.publish-form :deep(.el-input-number input) {
  text-align: left;
}
.publish-form :deep(.icon-field) {
  min-height: 40px;
}
.icon-sample,
.publish-note {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 13px;
  color: #56719d;
}
.icon-sample {
  align-self: end;
  height: 40px;
}
.publish-note {
  background: #f3f7ff;
  border-radius: 8px;
  padding: 14px 16px;
  line-height: 1.6;
}
:global(.el-dialog.publish-dialog) {
  padding: 0;
  margin-top: 5vh;
  border-radius: 15px;
  overflow: hidden;
}
:global(.publish-dialog .el-dialog__header) {
  border-bottom: 1px solid #e7ebf3;
  padding: 21px 24px;
}
:global(.publish-dialog .el-dialog__header small) {
  display: block;
  margin-top: 6px;
}
:global(.publish-dialog .el-dialog__footer) {
  border-top: 1px solid #e7ebf3;
  padding: 16px 24px;
}
:global(.publish-dialog .el-dialog__headerbtn) {
  top: 14px;
  right: 16px;
}
@media (max-width: 640px) {
  .publish-form {
    grid-template-columns: minmax(0, 1fr);
  }
  .icon-sample {
    display: none;
  }
}
.catalog-grid {
  display: grid;
  grid-template-columns: clamp(272px, 25%, 350px) minmax(0, 1fr);
  align-items: start;
  gap: 18px;
}
.banner,
.counts,
.name-link,
.node,
.role,
.mark {
  display: flex;
  align-items: center;
}
.banner {
  padding: 21px 23px;
  gap: 14px;
  background: linear-gradient(105deg, #f5f9ff, #fff 55%, #edf3ff);
  border-color: #dce7ff;
}
.intro {
  flex: 1;
}
.intro h2 {
  margin-bottom: 6px;
}
.counts > div {
  display: grid;
  text-align: center;
  padding: 0 24px;
  border-left: 1px solid #dbe4f5;
  font-size: 13px;
  color: #465c82;
}
.counts b {
  font-size: 24px;
  color: #162747;
  line-height: 1.25;
}
.mark {
  background: #e7efff;
  color: var(--blue);
  width: 34px;
  height: 34px;
  border-radius: 10px;
  justify-content: center;
  flex-shrink: 0;
}
.banner .mark {
  width: 45px;
  height: 45px;
}
.panel-heading {
  border-bottom: 1px solid #edf1f8;
  min-height: 62px;
  padding: 14px 19px;
}
.panel-heading h2 {
  flex-wrap: wrap;
  overflow-wrap: anywhere;
}
.tree {
  display: flex;
  flex-direction: column;
  height: clamp(475px, calc(100vh - 295px), 850px);
  position: sticky;
  top: 12px;
}
.tree-tools {
  display: grid;
  padding: 14px 16px 8px;
  gap: 12px;
}
.branches {
  overflow: auto;
  scrollbar-width: thin;
  padding: 0 11px 14px;
  flex: 1;
}
.node,
.name-link {
  background: none;
  border: 0;
  color: #344766;
  cursor: pointer;
  text-align: left;
  gap: 9px;
  transition: 0.15s;
}
.node {
  border-radius: 8px;
  width: 100%;
  padding: 10px 11px;
  min-height: 38px;
  margin: 2px 0;
  font-size: 13px;
}
.node span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.node small {
  margin-left: auto;
  padding: 2px 6px;
  background: #f1f5fc;
  border-radius: 6px;
}
.dir {
  font-weight: 650;
  min-height: 42px;
}
.leaves {
  border-left: 1px solid #e5ebf4;
  margin-left: 17px;
  padding-left: 5px;
}
.node.muted {
  color: #93a0b6;
}
.node:hover {
  background: #f6f8ff;
}
.node.active {
  background: #e8efff;
  color: var(--blue);
  font-weight: 650;
}
.details {
  min-width: 0;
}
.name-link {
  padding: 2px;
  word-break: break-word;
}
.name-link:hover {
  color: var(--blue);
}
dl {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 24px 15px;
  padding: 21px 23px 26px;
  margin: 0;
}
dt {
  font-size: 13px;
  color: #7584a1;
}
dd {
  margin: 8px 0 0;
  font-size: 14px;
  font-weight: 600;
  overflow-wrap: anywhere;
}
dd .el-button {
  margin-left: 6px;
}
.status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 500;
  border-radius: 12px;
  padding: 3px 8px;
  line-height: 1.35;
  color: #6f7a90;
  background: #f2f5fa;
  white-space: nowrap;
}
.status:before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}
.status.on {
  background: #e1f8f2;
  color: #008970;
}
code,
.role {
  background: #f1f5fd;
  color: #415a85;
  border-radius: 6px;
  padding: 3px 6px;
  font-size: 13px;
  overflow-wrap: anywhere;
}
.roles > div:last-child {
  padding: 16px 20px 20px;
  display: flex;
  gap: 9px;
  flex-wrap: wrap;
  font-size: 13px;
  color: #536888;
}
.role {
  padding: 6px 10px;
}
.catalog :deep(.el-button .el-icon + span) {
  margin-left: 5px;
}
@media (max-width: 1160px) {
  .counts > div {
    padding: 0 12px;
  }
  dl {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 960px) {
  .catalog-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .tree {
    position: static;
    height: 355px;
  }
  .page-heading,
  .banner {
    flex-wrap: wrap;
  }
  .counts {
    width: 100%;
    justify-content: space-around;
  }
  .counts > div {
    border: 0;
  }
  .heading-actions {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
  }
  .heading-actions .el-button {
    margin: 0;
  }
  .intro {
    min-width: 150px;
  }
}
.heading-actions .el-button {
  height: 38px;
  padding: 0 16px;
  font-weight: 600;
}
.heading-actions .el-button .el-icon {
  margin-right: 6px;
}
@media (min-width: 1200px) {
  .tree-tools input {
    height: 39px;
  }
  .tree-tools :deep(.el-input__wrapper) {
    min-height: 39px;
  }
  .tree {
    min-height: 555px;
  }
  .dir {
    min-height: 43px;
  }
}
@media (max-height: 940px) and (min-width: 961px) {
  dl {
    padding: 16px 21px;
    gap: 15px;
  }
  dd {
    margin-top: 5px;
  }
  .panel-heading {
    min-height: 54px;
    padding: 11px 18px;
  }
  .details :deep(.el-table .el-table__cell) {
    padding: 7px 0;
  }
  .details {
    gap: 14px;
  }
  .roles > div:last-child {
    padding: 12px 18px;
  }
}
</style>
