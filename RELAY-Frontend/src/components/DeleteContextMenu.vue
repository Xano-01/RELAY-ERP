<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import AppIcon from './AppIcon.vue'

const emit = defineEmits<{ remove: [] }>()
const visible = ref(false)
const x = ref(0)
const y = ref(0)
const blocked = ref('')
function close() {
  visible.value = false
}
function open(event: MouseEvent, reason = '') {
  x.value = Math.min(event.clientX, window.innerWidth - 165)
  y.value = Math.min(event.clientY, window.innerHeight - 54)
  blocked.value = reason
  visible.value = true
}
function remove() {
  if (blocked.value) return
  close()
  emit('remove')
}
function onKey(event: KeyboardEvent) {
  if (event.key === 'Escape') close()
}
onMounted(() => {
  window.addEventListener('pointerdown', close)
  window.addEventListener('keydown', onKey)
  window.addEventListener('resize', close)
})
onBeforeUnmount(() => {
  window.removeEventListener('pointerdown', close)
  window.removeEventListener('keydown', onKey)
  window.removeEventListener('resize', close)
})
defineExpose({ open, close })
</script>

<template>
  <Teleport to="body">
    <div
      v-if="visible"
      class="relay-context-menu"
      :style="{ left: x + 'px', top: y + 'px' }"
      role="menu"
      @pointerdown.stop
      @contextmenu.prevent
    >
      <button role="menuitem" type="button" :disabled="!!blocked" :title="blocked" @click="remove">
        <AppIcon name="Delete" :size="16" /> 删除
      </button>
      <small v-if="blocked">{{ blocked }}</small>
    </div>
  </Teleport>
</template>

<style scoped>
.relay-context-menu {
  position: fixed;
  z-index: 5000;
  width: 155px;
  padding: 5px;
  background: white;
  border: 1px solid #e0e7f2;
  border-radius: 8px;
  box-shadow: 0 8px 24px #283e6628;
}
.relay-context-menu button {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  color: var(--el-color-danger);
  background: transparent;
  border: none;
  border-radius: 5px;
  cursor: pointer;
}
.relay-context-menu button:hover:not(:disabled) {
  background: #fff0f0;
}
.relay-context-menu button:disabled {
  color: #a5aebd;
  cursor: not-allowed;
}
.relay-context-menu small {
  display: block;
  padding: 0 7px 5px;
  color: #8993a7;
  font-size: 11px;
}
</style>
