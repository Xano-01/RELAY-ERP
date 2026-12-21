<script setup lang="ts">
import type { TenantSummary } from '@/api/tenants'
import type { DictItem } from '@/api/system'
defineProps<{ rows: TenantSummary[]; industries: DictItem[] }>()
</script>
<template>
  <el-table :data="rows" row-key="code" empty-text="暂无公司租户">
    <el-table-column label="公司名称 / 租户编码" min-width="210">
      <template #default="{ row }"
        ><strong>{{ row.name }}</strong
        ><br /><small>{{ row.code }}</small></template
      >
    </el-table-column>
    <el-table-column label="所属行业" min-width="120">
      <template #default="{ row }">{{
        industries.find((i) => i.value === row.industry)?.label || row.industry || '—'
      }}</template></el-table-column
    >
    <el-table-column label="初始管理员" min-width="120">
      <template #default="{ row }"
        >{{ row.admin || '—' }}<br /><small>{{ row.username }}</small></template
      ></el-table-column
    >
    <el-table-column label="服务套餐" prop="plan" min-width="100" />
    <el-table-column label="服务到期日" prop="expiry" min-width="120" />
    <el-table-column label="月度单据上限" prop="quota" min-width="115" />
    <el-table-column label="月度 AI 次数" prop="aiLimit" min-width="110" />
    <el-table-column label="状态" min-width="90">
      <template #default="{ row }"
        ><el-tag :type="!row.enabled ? 'info' : row.expired ? 'danger' : 'success'">{{
          !row.enabled ? '已停用' : row.expired ? '已逾期' : '已启用'
        }}</el-tag></template
      >
    </el-table-column>
  </el-table>
</template>
