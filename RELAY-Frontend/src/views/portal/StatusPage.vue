<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
const route = useRoute(),
  router = useRouter(),
  auth = useAuthStore()
</script>
<template>
  <el-result
    :icon="route.meta.status === 403 ? 'warning' : 'info'"
    :title="String(route.meta.status)"
    :sub-title="String(route.meta.title)"
    ><template #extra
      ><el-button type="primary" @click="router.push('/' + auth.home)">返回工作台</el-button></template
    ></el-result
  >
</template>
