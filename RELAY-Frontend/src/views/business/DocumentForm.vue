<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { pageByKey } from '@/router/menu'
import { listDrafts, saveDraft, deleteDraft, saveRecord } from '@/api/records'
import type { Draft, DocumentLine } from '@/api/types'
import { products, suppliers, customers, warehouses } from '@/mock/data'
import { money } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
const route = useRoute(),
  router = useRouter(),
  auth = useAuthStore()
const page = computed(() => pageByKey[String(route.params.type)])
const initialLine = (): DocumentLine => ({ sku: '', name: '', unit: '件', factor: 1, quantity: 1, price: 0 })
const form = reactive<Draft>({
  id: String(route.params.draftId || crypto.randomUUID()),
  type: page.value.key,
  date: new Date().toISOString().slice(0, 10),
  partner: '',
  warehouse: warehouses[0],
  department: '采购部',
  applicant: auth.identity?.name || '',
  remark: '',
  lines: [initialLine()],
  updatedAt: '',
  version: 0,
})
const ready = ref(false),
  saving = ref(false),
  submitting = ref(false),
  dirty = ref(false),
  saved = ref(false),
  error = ref(''),
  done = ref(false)
const counterparties = computed(() => (page.value.group === '销售管理' ? customers : suppliers))
const total = computed(
  () =>
    form.lines.reduce(
      (amount, line) => amount + Math.round(line.quantity * line.factor * Math.round(line.price * 100)),
      0,
    ) / 100,
)
const quantity = computed(() => form.lines.reduce((sum, line) => sum + line.quantity * line.factor, 0))
let timer: ReturnType<typeof setTimeout> | undefined
let pending: Promise<void> | null = null
let revision = 0
function chooseSku(line: DocumentLine) {
  const product = products.find((p) => p.code === line.sku)
  if (product) {
    line.name = product.name + ' · ' + product.detail
    line.unit = product.unit
    line.factor = 1
    line.price = product.price
  }
}
function snapshot(): Draft {
  return JSON.parse(JSON.stringify(form)) as Draft
}
async function persist() {
  if (!auth.identity || done.value || !ready.value) return
  if (timer) clearTimeout(timer)
  if (pending) await pending
  if (done.value || !dirty.value) return
  const version = revision,
    snap = snapshot()
  snap.updatedAt = new Date().toISOString()
  snap.version = form.version + 1
  saving.value = true
  const identity = auth.identity
  pending = saveDraft(identity, snap)
    .then(() => {
      form.version = snap.version
      form.updatedAt = snap.updatedAt
      if (version === revision) {
        dirty.value = false
        saved.value = true
      }
    })
    .catch((e) => {
      error.value = e instanceof Error ? e.message : '草稿保存失败'
    })
    .finally(() => {
      saving.value = false
      pending = null
    })
  await pending
}
watch(
  () => [form.date, form.partner, form.warehouse, form.department, form.applicant, form.remark, form.lines],
  () => {
    if (!ready.value || done.value) return
    dirty.value = true
    saved.value = false
    revision++
    if (timer) clearTimeout(timer)
    timer = setTimeout(() => void persist(), 2000)
  },
  { deep: true },
)
onMounted(async () => {
  if (route.params.draftId && auth.identity) {
    try {
      const draft = (await listDrafts(auth.identity)).find((d) => d.id === form.id && d.type === form.type)
      if (draft) {
        Object.assign(form, JSON.parse(JSON.stringify(draft)))
        saved.value = true
      } else {
        error.value = '草稿不存在或已删除'
      }
    } catch {
      error.value = '草稿加载失败'
    }
  }
  ready.value = true
})
onBeforeUnmount(() => {
  if (timer) clearTimeout(timer)
})
onBeforeRouteLeave(async () => {
  if (done.value) return true
  if (dirty.value) {
    await persist()
    if (dirty.value) {
      try {
        await ElMessageBox.confirm('草稿尚未成功保存，确定离开？', '离开确认')
        return true
      } catch {
        return false
      }
    }
  }
  return true
})
async function submit() {
  if (!auth.identity || submitting.value) return
  if (
    !form.partner ||
    !form.date ||
    !form.warehouse ||
    !form.applicant ||
    !form.lines.length ||
    form.lines.some((l) => !l.sku || l.quantity <= 0 || l.factor <= 0 || l.price < 0)
  ) {
    error.value = '请填写往来单位、经办人与完整商品明细'
    return
  }
  submitting.value = true
  error.value = ''
  await persist()
  try {
    const id = crypto.randomUUID()
    await saveRecord(page.value, auth.identity, {
      id,
      code: `${page.value.prefix || 'DOC'}-${form.date.replaceAll('-', '').slice(2, 6)}-${id.slice(0, 5).toUpperCase()}`,
      date: form.date,
      partner: form.partner,
      name: form.lines.map((l) => l.name).join('、'),
      quantity: quantity.value,
      amount: total.value,
      applicant: form.applicant,
      status: '待审批',
      approvalStatus: 'PENDING',
    })
    done.value = true
    await deleteDraft(auth.identity, form.id)
    ElMessage.success('提交成功，等待审批')
    router.push('/' + page.value.key)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '提交失败'
  } finally {
    submitting.value = false
  }
}
</script>
<template>
  <div class="stack compose-page">
    <div class="page-heading">
      <div>
        <h1>新建{{ page.title }}</h1>
        <p>{{ page.group }} / 单据填写</p>
      </div>
      <div class="heading-actions">
        <small>{{
          saving ? '草稿保存中…' : dirty ? '有未保存修改' : saved ? '草稿已保存' : '新建草稿'
        }}</small><el-button @click="router.push('/' + page.key)">返回列表</el-button
        ><el-button @click="persist">保存草稿</el-button
        ><el-button type="primary" :loading="submitting" @click="submit">提交审批</el-button>
      </div>
    </div>
    <el-alert v-if="error" :title="error" type="warning" show-icon :closable="false" />
    <section class="panel form-section">
      <div class="panel-heading">
        <h2><span class="section-no">1</span> 基本信息</h2>
      </div>
      <el-form label-position="top" class="form-grid" @focusout="persist"
        ><el-form-item label="业务日期" required
          ><el-date-picker
            v-model="form.date"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%" /></el-form-item
        ><el-form-item label="往来单位" required
          ><el-select v-model="form.partner" placeholder="请选择往来单位" filterable style="width: 100%"
            ><el-option
              v-for="name in counterparties"
              :key="name"
              :label="name"
              :value="name" /></el-select></el-form-item
        ><el-form-item label="仓库" required
          ><el-select v-model="form.warehouse" style="width: 100%"
            ><el-option
              v-for="name in warehouses"
              :key="name"
              :label="name"
              :value="name" /></el-select></el-form-item
        ><el-form-item label="部门"
          ><el-select v-model="form.department" style="width: 100%"
            ><el-option
              v-for="name in ['采购部', '销售部', '仓储部', '财务部', '综合管理部']"
              :key="name"
              :label="name"
              :value="name" /></el-select></el-form-item
        ><el-form-item label="经办人" required><el-input v-model="form.applicant" /></el-form-item
        ><el-form-item label="制单人"><el-input :model-value="auth.identity?.name" disabled /></el-form-item
      ></el-form>
    </section>
    <section class="panel">
      <div class="panel-heading">
        <h2><span class="section-no">2</span> 商品明细</h2>
        <el-button @click="form.lines.push(initialLine())"><AppIcon name="Plus" /> 添加商品</el-button>
      </div>
      <div class="line-table">
        <table>
          <thead>
            <tr>
              <th>序号</th>
              <th>商品及规格</th>
              <th>计量单位</th>
              <th>换算率</th>
              <th>填单数量</th>
              <th>基本数量</th>
              <th>基本单位单价</th>
              <th>金额</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(line, i) in form.lines" :key="i">
              <td>{{ i + 1 }}</td>
              <td>
                <el-select v-model="line.sku" placeholder="选择商品" filterable @change="chooseSku(line)"
                  ><el-option
                    v-for="product in products"
                    :key="product.code"
                    :value="product.code"
                    :label="product.name + ' · ' + product.detail"
                /></el-select>
              </td>
              <td>
                <el-select v-model="line.factor" style="width: 90px"
                  ><el-option :value="1" :label="line.unit" /><el-option
                    :value="10"
                    :label="'箱(10' + line.unit + ')'"
                /></el-select>
              </td>
              <td>{{ line.factor }}</td>
              <td>
                <el-input-number v-model="line.quantity" :min="1" :precision="0" controls-position="right" />
              </td>
              <td>{{ line.quantity * line.factor }} {{ line.unit }}</td>
              <td><el-input-number v-model="line.price" :min="0" :precision="2" :controls="false" /></td>
              <td>{{ money(line.quantity * line.factor * line.price) }}</td>
              <td>
                <el-button
                  link
                  type="danger"
                  :disabled="form.lines.length === 1"
                  @click="form.lines.splice(i, 1)"
                  >删除</el-button
                >
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="form-summary">
        <span
          >合计基本数量 <b>{{ quantity }}</b></span
        ><span
          >含税金额 <strong>{{ money(total) }}</strong></span
        >
      </div>
    </section>
    <section class="panel form-section">
      <div class="panel-heading">
        <h2><span class="section-no">3</span> 补充信息</h2>
      </div>
      <el-form label-position="top" class="form-grid"
        ><el-form-item label="业务说明" class="full-width"
          ><el-input
            v-model="form.remark"
            type="textarea"
            :rows="4"
            placeholder="填写业务原因、交期或其他说明"
            @blur="persist" /></el-form-item
      ></el-form>
    </section>
  </div>
</template>
