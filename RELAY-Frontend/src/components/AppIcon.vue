<script setup lang="ts">
import * as icons from '@element-plus/icons-vue'
import { computed } from 'vue'
import { relayIcons } from './relayIcons'
const props = defineProps<{ name: string; size?: number }>()
const path = computed(() => (Object.hasOwn(relayIcons, props.name) ? relayIcons[props.name].path : ''))
const icon = computed(() =>
  Object.hasOwn(icons, props.name) ? icons[props.name as keyof typeof icons] : icons.Document,
)
</script>
<template>
  <el-icon :size="size || 19" aria-hidden="true">
    <svg
      v-if="path"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      stroke-width="1.8"
      stroke-linecap="round"
      stroke-linejoin="round"
    >
      <path :d="path" />
    </svg>
    <component v-else :is="icon" />
  </el-icon>
</template>
