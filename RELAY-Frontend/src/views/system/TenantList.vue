<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { tenantApi, type TenantSummary } from '@/api/tenants'
import { dictApi, type DictItem } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'
import TenantTable from './TenantTable.vue'
const auth = useAuthStore(),
  router = useRouter()
const rows = ref<TenantSummary[]>([]),
  industries = ref<DictItem[]>([]),
  keyword = ref(''),
  busy = ref(false),
  error = ref('')
const filtered = computed(() =>
  rows.value.filter((t) =>
    [t.code, t.name, t.admin, t.username]
      .join(' ')
      .toLowerCase()
      .includes(keyword.value.trim().toLowerCase()),
  ),
)
async function load() {
  busy.value = true
  error.value = ''
  try {
    const [data, options] = await Promise.all([tenantApi.list(), dictApi.options('industry')])
    rows.value = data
    industries.value = options
  } catch (e) {
    error.value = e instanceof Error ? e.message : '公司列表加载失败'
  } finally {
    busy.value = false
  }
}
onMounted(load)
</script>
<template>
  <div class="stack">
    <div class="page-heading">
      <h1>公司租户</h1>
      <div class="heading-actions">
        <el-button @click="load"><AppIcon name="reset" :size="16" />刷新</el-button>
        <el-button v-if="auth.can('tenants:create')" type="primary" @click="router.push('/tenants/new')"
          ><AppIcon name="plus" />新增租户</el-button
        >
      </div>
    </div>
    <el-alert v-if="error" type="error" :title="error" show-icon :closable="false" />
    <section v-loading="busy" class="panel">
      <div class="panel-heading">
        <h2>
          公司列表 <small>{{ filtered.length }} 家</small>
        </h2>
        <el-input
          v-model="keyword"
          clearable
          placeholder="搜索公司名称、编码或管理员"
          style="max-width: 280px"
          ><template #prefix><AppIcon name="search" :size="16" /></template
        ></el-input>
      </div>
      <TenantTable :rows="filtered" :industries="industries" />
    </section>
    <el-alert
      type="info"
      title="公司开通后，初始管理员可使用租户编码和账号登录企业工作台。其他业务权限由系统管理员在菜单管理中开放。"
      :closable="false"
      show-icon
    />
  </div>
</template>
