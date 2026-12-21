<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useTabsStore } from '@/stores/tabs'
import type { Scope } from '@/api/types'
import { isMock } from '@/api/http'
import { companies, mockAccounts } from '@/mock/data'
import Brand from '@/components/Brand.vue'
import AppIcon from '@/components/AppIcon.vue'
import artwork from '@/assets/supply-chain.svg?raw'
const stages = [
  { label: '采购协同', icon: 'buy', caption: '从发起请购到比价定标，跟进每一笔采购。' },
  { label: '库存管理', icon: 'stock', caption: '查看可用库存和在途数量，及时安排补货。' },
  { label: '订单履约', icon: 'ship', caption: '从销售报价到发货收款，跟进每一笔订单。' },
]
const stage = ref(-1)
const illustration = ref<HTMLElement>()
function follow(event: PointerEvent) {
  if (event.pointerType === 'touch' || !illustration.value) return
  const bounds = (event.currentTarget as HTMLElement).getBoundingClientRect()
  const x = ((event.clientX - bounds.left) / bounds.width - 0.5) * 19
  const y = ((event.clientY - bounds.top) / bounds.height - 0.5) * 12
  illustration.value.style.transform = 'translate3d(' + x + 'px,' + y + 'px,0)'
}
function resetPosition() {
  illustration.value?.style.removeProperty('transform')
}
const router = useRouter(),
  auth = useAuthStore(),
  tabs = useTabsStore()
const scope = ref<Scope>(isMock ? 'enterprise' : 'platform'),
  tenantCode = ref(isMock ? companies[0].code : ''),
  username = ref(isMock ? 'user_d' : 'admin'),
  password = ref(isMock ? 'relay123' : '')
const busy = ref(false),
  error = ref('')
const isPlatform = computed(() => scope.value === 'platform')
function choose(value: Scope) {
  scope.value = value
  username.value = isMock
    ? value === 'platform'
      ? 'platform'
      : 'user_d'
    : value === 'platform'
      ? 'admin'
      : ''
  error.value = ''
}
async function signIn() {
  if (busy.value) return
  if (!username.value || !password.value || (!isPlatform.value && !tenantCode.value)) {
    error.value = '请填写完整登录信息'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await auth.signIn({
      scope: scope.value,
      tenantCode: tenantCode.value,
      username: username.value,
      password: password.value,
    })
    tabs.clear()
    await router.replace('/' + auth.home)
    ElMessage.success('登录成功')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '登录失败，请稍后重试'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="login-shell">
    <section
      class="login-art"
      :data-stage="stage"
      @pointermove="follow"
      @pointerleave="resetPosition"
      @pointercancel="resetPosition"
    >
      <div class="login-brand"><Brand /><span>供应链 ERP</span></div>
      <div class="login-welcome">
        <h1>让供应链<span>环环相连</span></h1>
        <p>{{ stages[stage]?.caption || '从采购、仓储到交付，在同一个工作台协同。' }}</p>
      </div>
      <div
        ref="illustration"
        role="img"
        aria-label="采购、仓储和交付协同示意图"
        class="login-illustration"
        v-html="artwork"
      />
      <div class="login-feature">
        <button
          v-for="(item, index) in stages"
          :key="item.icon"
          type="button"
          :aria-pressed="stage === index"
          @click="stage = index"
        >
          <AppIcon :name="item.icon" :size="20" />{{ item.label }}
        </button>
      </div>
    </section>
    <section class="login-panel">
      <div class="login-card">
        <Brand />
        <h1>欢迎登录</h1>
        <p class="muted">选择身份，进入你的工作空间</p>
        <div class="login-tabs">
          <button :class="{ active: !isPlatform }" @click="choose('enterprise')">
            <AppIcon name="building" />企业登录</button
          ><button :class="{ active: isPlatform }" @click="choose('platform')">
            <AppIcon name="shield" />系统管理员
          </button>
        </div>
        <el-form label-position="top" @submit.prevent="signIn">
          <el-form-item v-if="!isPlatform" label="公司租户" required>
            <el-select v-if="isMock" v-model="tenantCode" size="large" style="width: 100%"
              ><el-option
                v-for="company in companies"
                :key="company.code"
                :value="company.code"
                :label="company.name + ' · ' + company.code"
            /></el-select>
            <el-input v-else v-model="tenantCode" placeholder="请输入公司租户编码" size="large" />
          </el-form-item>
          <el-form-item label="登录账号" required
            ><el-select v-if="isMock && !isPlatform" v-model="username" size="large" style="width: 100%"
              ><el-option
                v-for="account in mockAccounts"
                :key="account.username"
                :label="account.label"
                :value="account.username" /></el-select
            ><el-input v-else v-model="username" size="large" placeholder="请输入账号" autocomplete="username"
              ><template #prefix><AppIcon name="user" :size="17" /></template></el-input
          ></el-form-item>
          <el-form-item label="登录密码" required
            ><el-input
              v-model="password"
              type="password"
              size="large"
              show-password
              autocomplete="current-password"
              placeholder="请输入密码"
              ><template #prefix><AppIcon name="lock" :size="17" /></template></el-input
          ></el-form-item>
          <div v-if="isMock" class="login-hint">
            <AppIcon name="InfoFilled" :size="15" /> 演示密码 relay123
          </div>
          <el-alert
            v-if="error"
            :title="error"
            type="error"
            :closable="false"
            show-icon
            class="error-alert"
          />
          <el-button native-type="submit" type="primary" size="large" class="login-submit" :loading="busy"
            >登录{{ isPlatform ? '平台' : '工作台' }} <AppIcon name="ArrowRight"
          /></el-button>
        </el-form>
        <p v-if="isMock" class="login-note"><AppIcon name="Lock" :size="16" /> 当前为模拟数据环境</p>
      </div>
      <div class="login-edition">RELAY / SUPPLY CHAIN ERP V1.7.2</div>
    </section>
  </div>
</template>
