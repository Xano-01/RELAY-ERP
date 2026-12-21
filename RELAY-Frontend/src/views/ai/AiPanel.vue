<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/AppIcon.vue'
const input = ref(''),
  messages = ref([
    { role: 'assistant', text: '您好，我是 RELAY 助手。可以帮您了解采购进度、库存情况和审批待办。' },
  ]),
  loading = ref(false)
function send() {
  const prompt = input.value.trim()
  if (!prompt || loading.value) return
  messages.value.push({ role: 'user', text: prompt })
  input.value = ''
  loading.value = true
  setTimeout(() => {
    messages.value.push({
      role: 'assistant',
      text: '模拟查询结果：苏州中心仓目前库存整体正常，部分 SKU 低于安全库存。您可前往「库存与 ATP」核对明细，或在补货建议中查看采购计划。',
    })
    loading.value = false
  }, 500)
}
</script>
<template>
  <div class="ai-panel">
    <div class="ai-info"><AppIcon name="MagicStick" /> AI 内容为模拟建议，请核对业务资料。</div>
    <div class="messages">
      <div v-for="(msg, i) in messages" :key="i" :class="['message', msg.role]">{{ msg.text }}</div>
      <div v-if="loading" class="message assistant">正在查询…</div>
    </div>
    <div class="ai-input">
      <el-input
        v-model="input"
        type="textarea"
        :rows="3"
        placeholder="请输入问题…"
        @keydown.ctrl.enter="send"
      /><el-button type="primary" :disabled="!input.trim()" :loading="loading" @click="send">发送</el-button>
    </div>
  </div>
</template>
