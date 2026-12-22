<script setup lang="ts">
import type { MdmRow } from '@/api/mdm'

defineProps<{ types: MdmRow[]; readonly?: boolean }>()
const selected = defineModel<string[]>({ required: true })
</script>

<template>
  <el-select
    v-model="selected"
    class="attribute-select"
    multiple
    filterable
    clearable
    :multiple-limit="30"
    :disabled="readonly"
    aria-label="辅助属性"
    placeholder="选择辅助属性，如颜色、尺码、品牌"
    no-data-text="暂无辅助属性，请先在辅助属性页面维护"
  >
    <el-option
      v-for="type in types.filter((item) => item.enabled || selected.includes(item.id))"
      :key="type.id"
      :label="type.name"
      :value="type.id"
    />
  </el-select>
</template>

<style scoped>
.attribute-select {
  width: 100%;
}
</style>
