<script setup lang="ts">
import { ref, computed } from 'vue'
import * as icons from '@element-plus/icons-vue'
import AppIcon from './AppIcon.vue'
import { relayIcons } from './relayIcons'
const model = defineModel<string>({ required: true })
const visible = ref(false)
const keyword = ref('')
const options = [...Object.keys(relayIcons), ...Object.keys(icons)]
const label = (key: string) => relayIcons[key]?.label || key
const keywords: Record<string, string> = {
  home: '平台总览 首页',
  building: '公司租户',
  route: '菜单管理 工作流',
  brain: 'AI 模型配置',
  book: '数据字典',
  shield: '平台审计',
  folder: '草稿箱',
  stock: '库存管理',
  ship: '订单履约',
}
const filtered = computed(() =>
  options.filter((key) =>
    (key + ' ' + label(key) + ' ' + (keywords[key] || ''))
      .toLowerCase()
      .includes(keyword.value.trim().toLowerCase()),
  ),
)
function select(key: string) {
  model.value = key
  visible.value = false
}
</script>
<template>
  <el-popover
    v-model:visible="visible"
    trigger="click"
    placement="bottom-start"
    width="min(376px,90vw)"
    @show="keyword = ''"
  >
    <template #reference>
      <button type="button" class="icon-field" aria-label="选择图标" :aria-expanded="visible">
        <AppIcon :name="model" />{{ label(model) || '选择图标' }}<AppIcon name="ArrowDown" :size="13" />
      </button>
    </template>
    <el-input v-model="keyword" clearable placeholder="搜索图标名称或英文标识" />
    <div class="icon-grid" :key="keyword">
      <button
        v-for="key in filtered"
        :key="key"
        type="button"
        :title="label(key) + ' · ' + key"
        :aria-pressed="model === key"
        @click="select(key)"
      >
        <AppIcon :name="key" :size="21" /><span>{{ label(key) }}</span>
      </button>
      <small v-if="!filtered.length">没有匹配的图标</small>
    </div>
  </el-popover>
</template>
<style scoped>
.icon-field {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 11px;
  min-height: 34px;
  background: white;
  border: 1px solid var(--el-border-color);
  border-radius: 8px;
}
.icon-field:hover,
.icon-field[aria-expanded='true'] {
  border-color: var(--blue);
}
.icon-field .el-icon:last-child {
  margin-left: auto;
}
.icon-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 4px;
  max-height: 248px;
  overflow-y: auto;
  margin-top: 10px;
}
.icon-grid button {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 8px 3px;
  border: 0;
  border-radius: 8px;
  background: white;
  font-size: 12px;
}
.icon-grid button:hover,
.icon-grid button[aria-pressed='true'] {
  background: #edf3ff;
  color: var(--blue);
}
.icon-grid span {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.icon-grid small {
  grid-column: 1/-1;
  text-align: center;
  padding: 15px;
}
</style>
