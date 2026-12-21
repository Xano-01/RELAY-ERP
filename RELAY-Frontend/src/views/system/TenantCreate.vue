<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormItemRule } from 'element-plus'
import { newCompany, tenantApi, type Company } from '@/api/tenants'
import { dictApi, type DictItem } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import { useTenantDrafts } from '@/stores/tenantDrafts'
import AppIcon from '@/components/AppIcon.vue'

const auth = useAuthStore(),
  drafts = useTenantDrafts(),
  router = useRouter(),
  route = useRoute()
const draftId = String(route.params.draftId || crypto.randomUUID())
const initial = drafts.drafts.find((x) => x.id === draftId)
const form = reactive<Company>({ ...newCompany(), ...initial?.data })
const password = ref(''),
  formRef = ref<FormInstance>(),
  error = ref(''),
  saving = ref(false),
  industries = ref<DictItem[]>([]),
  loading = ref(true)
const model = computed(() => ({ ...form, password: password.value }))
const plans: Record<string, [number, number]> = {
  标准版: [200, 100],
  专业版: [2000, 1000],
  企业版: [20000, 10000],
}
const entities = ['有限责任公司', '股份有限公司', '合伙企业', '其他']
const today = new Date().setHours(0, 0, 0, 0)
function updateQuota(value: string) {
  ;[form.quota, form.aiLimit] = plans[value]
}
type Field = [keyof Company | 'code' | 'password', string, number, boolean?, number?, string?]
const sections: { title: string; icon: string; fields: Field[] }[] = [
  {
    title: '工商信息',
    icon: 'building',
    fields: [
      ['name', '公司全称', 160, true, 2, '与营业执照一致'],
      ['shortName', '企业简称', 64],
      ['code', '租户编码', 0],
      ['uscc', '统一社会信用代码', 18, true, 1, '18 位字母或数字'],
      ['entity', '企业类型', 32, true],
      ['industry', '所属行业', 100, true],
      ['legal', '法定代表人', 64, true],
      ['founded', '成立日期', 0],
      ['capital', '注册资本（万元）', 0],
      ['region', '所在省市区', 128, true, 2],
      ['address', '注册地址', 255, true, 2],
      ['office', '办公地址', 255, false, 2],
    ],
  },
  {
    title: '企业联系人与初始管理员',
    icon: 'people',
    fields: [
      ['contact', '业务联系人', 64, true],
      ['tel', '联系电话', 24, true],
      ['email', '联系邮箱', 128, false, 2],
      ['admin', '租户管理员姓名', 64, true],
      ['adminPhone', '管理员手机', 11, true],
      ['adminMail', '管理员邮箱', 128, true, 2],
      ['username', '管理员登录账号', 64, true, 2, '3 至 64 位字母、数字、点、短横线或下划线'],
      ['password', '初始密码', 72, true, 2, '至少 8 位，最多 72 字节'],
    ],
  },
  {
    title: '开票资料',
    icon: 'card',
    fields: [
      ['invoice', '发票抬头', 160, false, 2, '留空时使用公司全称'],
      ['bank', '开户银行', 128],
      ['account', '结算账号', 32],
      ['billing', '发票接收邮箱', 128],
      ['billAddress', '开票地址及电话', 255, false, 2],
      ['finance', '财务联系人', 64],
    ],
  },
  {
    title: '订阅与服务',
    icon: 'shield',
    fields: [
      ['plan', '服务套餐', 16, true],
      ['start', '服务开始日', 0, true],
      ['expiry', '服务到期日', 0, true],
      ['contract', '合同编号', 80],
      ['quota', '月度单据上限', 0, true],
      ['aiLimit', '月度 AI 次数', 0, true],
      ['remark', '备注', 500, false, 2],
    ],
  },
]
const rules: Record<string, FormItemRule[]> = {
  uscc: [{ pattern: /^[a-zA-Z0-9]{18}$/, message: '请填写 18 位字母或数字' }],
  tel: [{ pattern: /^[+0-9][0-9 -]{5,22}[0-9]$/, message: '联系电话格式不正确' }],
  adminPhone: [{ pattern: /^1[3-9]\d{9}$/, message: '请填写 11 位手机号' }],
  username: [
    { pattern: /^[A-Za-z0-9_.-]{3,64}$/, message: '账号应为 3 至 64 位字母、数字、点、短横线或下划线' },
  ],
  password: [
    { min: 8, message: '初始密码至少 8 位' },
    {
      validator: (_, value, cb) =>
        cb(new TextEncoder().encode(value).length > 72 ? new Error('初始密码不能超过 72 字节') : undefined),
    },
  ],
  account: [{ pattern: /^\d{8,32}$/, message: '请填写 8 至 32 位数字' }],
}
for (const key of ['email', 'adminMail', 'billing'])
  rules[key] = [{ type: 'email', message: '邮箱格式不正确' }]
for (const [key, label, , required] of sections.flatMap((s) => s.fields)) {
  if (required) rules[key] = [{ required: true, message: '请填写' + label }, ...(rules[key] || [])]
}
async function load() {
  loading.value = true
  try {
    industries.value = await dictApi.options('industry')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '行业加载失败'
  } finally {
    loading.value = false
  }
}
onMounted(() => {
  if (route.params.draftId && !initial) {
    ElMessage.warning('草稿已失效')
    void router.replace('/tenants')
    return
  }
  void load()
})
const hasDraft = computed(() => drafts.drafts.some((item) => item.id === draftId))
watch(form, () => {
  if (!saving.value && auth.canAccess('tenantDrafts')) drafts.save(draftId, form)
})
function saveDraft() {
  drafts.save(draftId, form)
  ElMessage.success('草稿已保存在当前页面会话，不含密码')
}
async function submit() {
  if (saving.value || loading.value) return
  error.value = ''
  if (!(await formRef.value?.validate().catch(() => false)) || saving.value) return
  saving.value = true
  try {
    const result = await tenantApi.create({
      ...form,
      uscc: form.uscc.toUpperCase(),
      password: password.value,
    })
    password.value = ''
    drafts.remove(draftId)
    await router.replace('/tenants')
    void ElMessageBox.alert(
      '租户编码　' + result.code + '　　管理员账号　' + result.username,
      result.name + ' 已开通',
      { confirmButtonText: '知道了', type: 'success' },
    )
  } catch (e) {
    error.value = e instanceof Error ? e.message : '开通失败'
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <div class="stack tenant-create">
    <div class="page-heading">
      <div class="title-row">
        <el-button circle aria-label="返回公司租户" @click="router.push('/tenants')"
          ><AppIcon name="back"
        /></el-button>
        <h1>开通公司租户</h1>
        <el-tag type="info">草稿</el-tag>
      </div>
      <el-button v-if="auth.canAccess('tenantDrafts')" @click="router.push('/tenantDrafts')"
        ><AppIcon name="folder" />草稿箱</el-button
      >
    </div>
    <el-form
      ref="formRef"
      :model="model"
      :rules="rules"
      :disabled="saving"
      scroll-to-error
      :scroll-into-view-options="{ block: 'center' }"
      label-position="top"
      class="stack"
      @submit.prevent="submit"
    >
      <section v-for="section in sections" :key="section.title" class="panel">
        <div class="panel-heading">
          <h2><AppIcon :name="section.icon" />{{ section.title }}</h2>
          <small v-if="section.icon === 'shield'">套餐预填配额，可单独调整</small>
        </div>
        <div class="fields">
          <el-form-item
            v-for="[key, label, max, , span, placeholder] in section.fields"
            :key="key"
            :label="label"
            :prop="key"
            :class="{ wide: span === 2 }"
          >
            <el-input v-if="key === 'code'" disabled placeholder="开通后自动分配" />
            <el-input
              v-else-if="key === 'password'"
              v-model="password"
              type="password"
              show-password
              autocomplete="new-password"
              :maxlength="max"
              :placeholder="placeholder"
            />
            <el-select v-else-if="key === 'entity'" v-model="form.entity"
              ><el-option v-for="v in entities" :key="v" :value="v"
            /></el-select>
            <el-select v-else-if="key === 'plan'" v-model="form.plan" @change="updateQuota"
              ><el-option v-for="v in Object.keys(plans)" :key="v" :value="v"
            /></el-select>
            <el-select
              v-else-if="key === 'industry' && (loading || industries.length)"
              v-model="form.industry"
              filterable
              :loading="loading"
              ><el-option
                v-for="option in industries"
                :key="option.value"
                :label="option.label"
                :value="option.value"
            /></el-select>
            <el-date-picker
              v-else-if="key === 'start' || key === 'expiry' || key === 'founded'"
              v-model="form[key]"
              value-format="YYYY-MM-DD"
              type="date"
              :disabled-date="
                (d: Date) => (key === 'expiry' ? d.getTime() < today : d.getTime() > Date.now())
              "
            />
            <el-input-number
              v-else-if="key === 'capital' || key === 'quota' || key === 'aiLimit'"
              v-model="form[key]"
              :controls="false"
              :min="key === 'quota' ? 32 : 0"
              :max="key === 'capital' ? 99999999999999 : 100000"
              :precision="key === 'capital' ? 2 : 0"
            />
            <el-input
              v-else
              v-model.trim="form[key]"
              :name="key"
              :maxlength="max"
              :placeholder="placeholder || (key === 'industry' ? '请输入所属行业' : '')"
              autocomplete="off"
            />
          </el-form-item>
        </div>
      </section>
      <div class="form-dock">
        <el-alert v-if="error" type="error" :title="error" show-icon @close="error = ''" />
        <small v-else-if="hasDraft"
          ><AppIcon name="check" :size="14" /> 草稿已暂存，刷新或退出后清除，不含密码</small
        >
        <small v-else>开通后可在菜单管理中配置业务权限</small>
        <div class="heading-actions">
          <el-button v-if="auth.canAccess('tenantDrafts')" @click="saveDraft"
            ><AppIcon name="save" :size="16" />保存草稿</el-button
          >
          <el-button type="primary" native-type="submit" :loading="saving" :disabled="loading"
            >确认开通<AppIcon name="arrow" :size="16"
          /></el-button>
        </div>
      </div>
    </el-form>
  </div>
</template>
<style scoped>
.title-row,
.form-dock {
  display: flex;
  align-items: center;
  gap: 12px;
}
.panel-heading {
  border-bottom: 1px solid var(--line);
  min-height: 56px;
}
.panel-heading .el-icon {
  color: var(--blue);
}
.fields {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  column-gap: 20px;
  row-gap: 5px;
  padding: 18px 22px 6px;
}
.wide {
  grid-column: span 2;
}
.fields :deep(.el-date-editor),
.fields :deep(.el-input-number) {
  width: 100%;
}
.fields :deep(.el-input-number input) {
  text-align: left;
}
.form-dock {
  position: sticky;
  bottom: 10px;
  z-index: 3;
  justify-content: space-between;
  padding: 14px 20px;
  background: white;
  border: 1px solid var(--line);
  border-radius: 12px;
  box-shadow: 0 4px 24px #22376c14;
}
.form-dock .heading-actions {
  flex: none;
}
@media (max-width: 1200px) {
  .fields {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 740px) {
  .fields {
    grid-template-columns: 1fr;
  }
  .wide {
    grid-column: span 1;
  }
  .form-dock {
    flex-wrap: wrap;
  }
}
</style>
