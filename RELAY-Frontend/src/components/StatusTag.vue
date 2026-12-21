<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ status: string; approvalCode?: string }>()
const approvalTones: Record<string, 'success' | 'warning' | 'danger' | 'info' | 'primary'> = {
  DRAFT: 'info',
  PENDING: 'warning',
  IN_REVIEW: 'primary',
  APPROVED: 'success',
  REJECTED: 'danger',
  WITHDRAWN: 'info',
}
const type = computed(() =>
  props.approvalCode
    ? approvalTones[props.approvalCode] || 'info'
    : /完成|正常|启用|通过|已审批|汇总/.test(props.status)
      ? 'success'
      : /预警|待审批|执行中|处理中/.test(props.status)
        ? 'warning'
        : /停用|关闭|失败|拒绝|驳回/.test(props.status)
          ? 'danger'
          : props.status === '草稿'
            ? 'info'
            : 'primary',
)
</script>
<template>
  <el-tag round effect="light" :type="type">{{ status || '—' }}</el-tag>
</template>
