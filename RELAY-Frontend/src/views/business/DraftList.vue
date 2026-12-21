<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox, ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { listDrafts, deleteDraft } from '@/api/records'
import type { Draft } from '@/api/types'
import { pageByKey } from '@/router/menu'
import { money } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { isMock } from '@/api/http'
import { dictApi } from '@/api/system'
import { approvalDictionary, approvalText } from '@/api/approval'
const auth = useAuthStore(),
  router = useRouter(),
  rows = ref<Draft[]>([]),
  loading = ref(false)
const draftLabel = ref(approvalText('DRAFT'))
async function load() {
  if (!auth.identity) return
  loading.value = true
  try {
    rows.value = await listDrafts(auth.identity)
  } finally {
    loading.value = false
  }
}
onMounted(async () => {
  await load()
  if (!isMock) {
    try {
      draftLabel.value =
        (await dictApi.options(approvalDictionary)).find((item) => item.value === 'DRAFT')?.label ||
        draftLabel.value
    } catch (error) {
      ElMessage.error(error instanceof Error ? error.message : '审批状态加载失败')
    }
  }
})
const draftAmount = (draft: Draft) =>
  draft.lines.reduce((sum, line) => sum + line.quantity * line.factor * line.price, 0)
async function remove(row: Draft) {
  if (!auth.identity) return
  try {
    await ElMessageBox.confirm('确认删除该草稿？', '删除草稿', { type: 'warning' })
    await deleteDraft(auth.identity, row.id)
    await load()
    ElMessage.success('草稿已删除')
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error('草稿删除失败')
  }
}
</script>
<template>
  <div class="stack">
    <div class="page-heading">
      <div>
        <h1>草稿箱</h1>
        <p>未提交的业务单据，支持继续编辑和删除</p>
      </div>
      <el-button @click="load"><AppIcon name="Refresh" /> 刷新</el-button>
    </div>
    <section class="panel">
      <el-table v-loading="loading" :data="rows" empty-text="暂无草稿"
        ><el-table-column label="单据类型" min-width="140"
          ><template #default="{ row }">{{
            pageByKey[row.type]?.title || row.type
          }}</template></el-table-column
        ><el-table-column prop="partner" label="往来单位" min-width="180" /><el-table-column
          prop="date"
          label="业务日期"
          min-width="125"
        /><el-table-column label="金额" min-width="130"
          ><template #default="{ row }">{{ money(draftAmount(row)) }}</template></el-table-column
        ><el-table-column label="审批状态" width="115"
          ><template #default
            ><StatusTag :status="draftLabel" approval-code="DRAFT" /></template></el-table-column
        ><el-table-column prop="updatedAt" label="最后保存" min-width="180" /><el-table-column
          label="操作"
          width="150"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="router.push(`/document/${row.type}/${row.id}`)"
              >继续编辑</el-button
            ><el-button link type="danger" @click="remove(row)">删除</el-button></template
          ></el-table-column
        ></el-table
      >
    </section>
  </div>
</template>
