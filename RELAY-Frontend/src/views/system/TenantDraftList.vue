<script setup lang="ts">
import { useTenantDrafts } from '@/stores/tenantDrafts'
import { useAuthStore } from '@/stores/auth'
const store = useTenantDrafts(),
  auth = useAuthStore()
</script>
<template>
  <div class="stack">
    <div class="page-heading">
      <div>
        <h1>草稿箱</h1>
        <p>租户草稿仅在当前页面会话保留，刷新或退出后清除。初始密码不会保存。</p>
      </div>
    </div>
    <section class="panel">
      <el-table :data="store.drafts" empty-text="暂无租户草稿">
        <el-table-column label="公司全称" min-width="180"
          ><template #default="{ row }">{{ row.data.name || '待填写' }}</template></el-table-column
        >
        <el-table-column label="保存时间" prop="updated" min-width="160" />
        <el-table-column label="操作" min-width="160"
          ><template #default="{ row }">
            <el-button
              v-if="auth.can('tenants:create')"
              type="primary"
              link
              @click="$router.push('/tenants/new/' + row.id)"
              >继续填写</el-button
            >
            <el-popconfirm title="删除此草稿？" @confirm="store.remove(row.id)"
              ><template #reference><el-button type="danger" link>删除</el-button></template></el-popconfirm
            >
          </template></el-table-column
        >
      </el-table>
    </section>
  </div>
</template>
