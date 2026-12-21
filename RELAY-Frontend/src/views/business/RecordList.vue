<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { pageByKey } from '@/router/menu'
import { listRecords, saveRecord, transitionApproval } from '@/api/records'
import { businessMock, isMock } from '@/api/http'
import { dictApi } from '@/api/system'
import {
  approvalActions,
  approvalDictionary,
  approvalProgress,
  approvalStates,
  approvalStatusOf,
  approvalText,
} from '@/api/approval'
import type { ApprovalAction } from '@/api/approval'
import type { Column, Row } from '@/api/types'
import { money, number } from '@/utils/format'
import { warehouses } from '@/mock/data'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
const route = useRoute(),
  router = useRouter(),
  auth = useAuthStore()
const page = computed(() => pageByKey[String(route.meta.pageKey)])
const rows = ref<Row[]>([]),
  total = ref(0),
  loading = ref(false),
  error = ref(''),
  detail = ref<Row | null>(null),
  drawer = ref(false),
  editor = ref(false),
  saving = ref(false)
const edit = reactive<Row>({ id: '', code: '', name: '', detail: '', category: '', status: '已启用' })
const filter = reactive({
  keyword: '',
  status: '',
  approvalStatus: '',
  pageNum: 1,
  pageSize: 20,
  warehouse: '',
})
const columns = computed<Column[]>(() =>
  page.value.kind === 'report'
    ? [
        { key: 'code', label: '编码', width: 150 },
        { key: 'name', label: '商品 / 项目', width: 190 },
        { key: 'category', label: '分类' },
        { key: 'quantity', label: '数量', format: 'number' },
        { key: 'amount', label: '金额', format: 'money' },
        { key: 'status', label: '状态', format: 'status' },
      ]
    : page.value.columns || [],
)
const statuses = computed(() =>
  page.value.kind === 'document'
    ? ['待审批', '审批中', '已审批', '已驳回', '已撤回', '执行中', '已完成', '已关闭']
    : page.value.kind === 'stock'
      ? ['库存正常', '库存预警']
      : ['已启用', '已停用', '已汇总'],
)
const isDocument = computed(() => page.value.kind === 'document'),
  isStock = computed(() => page.value.kind === 'stock'),
  isMaster = computed(() => page.value.kind === 'master')
const hasApproval = computed(() => isDocument.value)
const approvalOptions = ref<{ value: string; label: string }[]>(isMock ? [...approvalStates] : [])
async function loadApprovalOptions() {
  if (!hasApproval.value || isMock) return
  try {
    approvalOptions.value = await dictApi.options(approvalDictionary)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '审批状态字典加载失败')
  }
}
function approvalLabel(row: Row) {
  const code = approvalStatusOf(row)
  return approvalOptions.value.find((option) => option.value === code)?.label || approvalText(code)
}
const canCreate = computed(
  () =>
    auth.can(`${page.value.key}:create`) &&
    (isDocument.value || isMaster.value) &&
    page.value.key !== 'todo' &&
    (isMock || page.value.key !== 'tenants'),
)
const sourcePage = (row: Row) =>
  page.value.key === 'todo' ? pageByKey[String(row.documentType)] : page.value
const actionsFor = (row: Row) =>
  businessMock && hasApproval.value && auth.identity && sourcePage(row)
    ? approvalActions(row, sourcePage(row).key, auth.identity)
    : []
function progressLabel(row: Row) {
  const source = sourcePage(row)
  if (!source || !approvalStatusOf(row)) return ''
  const progress = approvalProgress(row, source.key)
  return (
    `${progress.completed}/${progress.plan.stages.length}` +
    (['PENDING', 'IN_REVIEW'].includes(approvalStatusOf(row)) && progress.current
      ? ` · ${progress.current.name}`
      : '')
  )
}
const actionLabels: Record<ApprovalAction, string> = {
  approve: '审核',
  reject: '驳回',
  withdraw: '撤回',
  resubmit: '重新提交',
}
const eventLabels = {
  submit: '提交审批',
  approve: '审核通过',
  reject: '驳回',
  withdraw: '撤回',
  resubmit: '重新提交',
}
const detailProgress = computed(() =>
  detail.value && sourcePage(detail.value)
    ? approvalProgress(detail.value, sourcePage(detail.value).key)
    : null,
)
const approving = ref(false)
async function act(row: Row, action: ApprovalAction) {
  if (!actionsFor(row).includes(action) || !auth.identity || approving.value) return
  let comment = ''
  try {
    if (action === 'reject' || action === 'approve') {
      const result = await ElMessageBox.prompt(
        action === 'reject' ? '请填写驳回原因' : '请输入审核意见（可选）',
        `${actionLabels[action]} · ${row.code}`,
        {
          confirmButtonText: action === 'approve' ? '审核通过' : '确认驳回',
          cancelButtonText: '取消',
          inputType: 'textarea',
          inputValidator: (value) => action !== 'reject' || Boolean(value?.trim()) || '请填写驳回原因',
        },
      )
      comment = result.value || ''
    } else
      await ElMessageBox.confirm(`确认${actionLabels[action]}单据「${row.code}」？`, actionLabels[action], {
        type: 'warning',
      })
  } catch {
    return
  }
  if (!actionsFor(row).includes(action) || !auth.identity || approving.value) return
  approving.value = true
  try {
    const source = sourcePage(row)
    const saved = await transitionApproval(
      source,
      auth.identity,
      String(row.documentId || row.id),
      Number(row.version || 0),
      action,
      comment,
    )
    if (detail.value?.id === row.id)
      detail.value =
        page.value.key === 'todo'
          ? { ...saved, id: row.id, documentId: saved.id, documentType: source.key }
          : saved
    ElMessage.success(
      action === 'approve' && approvalStatusOf(saved) === 'IN_REVIEW'
        ? '本级审核通过，等待下一级审批'
        : action === 'approve'
          ? '全部审批通过'
          : `${actionLabels[action]}成功`,
    )
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '审核失败')
  } finally {
    approving.value = false
  }
}
let requestSequence = 0
async function load() {
  if (!auth.identity) return
  const seq = ++requestSequence
  loading.value = true
  error.value = ''
  try {
    const result = await listRecords(page.value, auth.identity, { ...filter })
    if (seq === requestSequence) {
      rows.value = result.list
      total.value = result.total
    }
  } catch (e) {
    if (seq === requestSequence) error.value = e instanceof Error ? e.message : '查询失败'
  } finally {
    if (seq === requestSequence) loading.value = false
  }
}
function selectWarehouse(warehouse: string) {
  filter.warehouse = filter.warehouse === warehouse ? '' : warehouse
  search()
}
function search() {
  filter.pageNum = 1
  load()
}
function reset() {
  Object.assign(filter, { keyword: '', status: '', approvalStatus: '', pageNum: 1, warehouse: '' })
  load()
}
function create() {
  if (isDocument.value) {
    router.push(`/document/${page.value.key}`)
    return
  }
  Object.assign(edit, {
    id: crypto.randomUUID(),
    code: '',
    name: '',
    detail: '',
    category: '',
    status: '已启用',
  })
  editor.value = true
}
function show(row: Row) {
  detail.value = row
  drawer.value = true
}
function editRow(row: Row) {
  Object.assign(edit, row)
  editor.value = true
}
async function save() {
  if (!auth.identity || !String(edit.name).trim() || !String(edit.code).trim()) {
    ElMessage.warning('请填写编码与名称')
    return
  }
  saving.value = true
  try {
    await saveRecord(page.value, auth.identity, { ...edit })
    editor.value = false
    ElMessage.success('保存成功')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
function csv() {
  const lines = [
    columns.value.map((c) => c.label).join(','),
    ...rows.value.map((row) =>
      columns.value
        .map(
          (c) =>
            '"' +
            String(c.key === 'approvalStatus' ? approvalLabel(row) : (row[c.key] ?? '')).replaceAll(
              '"',
              '""',
            ) +
            '"',
        )
        .join(','),
    ),
  ]
  const url = URL.createObjectURL(
    new Blob(['\ufeff' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' }),
  )
  const a = document.createElement('a')
  a.href = url
  a.download = `${page.value.title}.csv`
  a.click()
  URL.revokeObjectURL(url)
}
onMounted(() => {
  void loadApprovalOptions()
  void load()
})
watch(
  () => filter.pageSize,
  () => {
    filter.pageNum = 1
    load()
  },
)
</script>
<template>
  <div class="stack record-page">
    <div class="page-heading">
      <div>
        <h1>{{ page.title }}</h1>
        <p>
          {{ page.group }} /
          {{
            isStock
              ? '分仓库存与可承诺数量'
              : isDocument
                ? '单据查询与业务处理'
                : isMaster
                  ? '基础资料与配置'
                  : '业务数据查询'
          }}
        </p>
      </div>
      <div class="heading-actions">
        <el-button v-perm="`${page.key}:export`" @click="csv"><AppIcon name="Download" /> 导出</el-button
        ><el-button v-if="canCreate" type="primary" @click="create"
          ><AppIcon name="Plus" /> {{ isDocument ? '新建单据' : '新增' }}</el-button
        >
      </div>
    </div>
    <div v-if="isStock" class="warehouse-grid">
      <button
        v-for="(warehouse, i) in warehouses"
        :key="warehouse"
        :class="['warehouse-card', { selected: filter.warehouse === warehouse }]"
        @click="selectWarehouse(warehouse)"
      >
        <span><AppIcon name="OfficeBuilding" /> {{ warehouse }}</span
        ><strong>{{ (628 + i * 185).toLocaleString() }}</strong
        ><small>库存现存量</small>
        <div class="warehouse-meter"><i :style="{ width: 55 + i * 9 + '%' }" /></div>
      </button>
    </div>
    <div v-else-if="isDocument" class="list-metrics">
      <div class="panel">
        <span>全部单据</span><strong>{{ total }}</strong>
      </div>
      <div class="panel">
        <span>待审批 / 审批中</span
        ><strong>{{
          rows.filter((r) => ['PENDING', 'IN_REVIEW'].includes(approvalStatusOf(r))).length
        }}</strong>
      </div>
      <div class="panel">
        <span>执行中</span><strong>{{ rows.filter((r) => r.status === '执行中').length }}</strong>
      </div>
      <div class="panel">
        <span>已完成</span><strong>{{ rows.filter((r) => r.status === '已完成').length }}</strong>
      </div>
    </div>
    <section class="panel list-panel">
      <div class="filters">
        <el-input
          v-model="filter.keyword"
          placeholder="搜索编号、名称、往来单位"
          clearable
          @keyup.enter="search"
          ><template #prefix><AppIcon name="Search" :size="16" /></template></el-input
        ><el-select v-model="filter.status" placeholder="全部状态" clearable
          ><el-option v-for="status in statuses" :key="status" :label="status" :value="status" /></el-select
        ><el-select v-if="hasApproval" v-model="filter.approvalStatus" placeholder="全部审批状态" clearable
          ><el-option
            v-for="option in approvalOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value" /></el-select
        ><el-select v-if="isStock" v-model="filter.warehouse" placeholder="全部仓库" clearable
          ><el-option
            v-for="warehouse in warehouses"
            :key="warehouse"
            :label="warehouse"
            :value="warehouse" /></el-select
        ><el-button type="primary" @click="search">查询</el-button><el-button @click="reset">重置</el-button
        ><span class="filter-extra" /><el-button @click="load"><AppIcon name="Refresh" /> 刷新</el-button>
      </div>
      <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" />
      <el-table v-loading="loading" stripe :data="rows" row-key="id" empty-text="暂无匹配数据"
        ><el-table-column type="index" width="54" label="#" /><el-table-column
          v-for="col in columns"
          :key="col.key"
          :label="col.label"
          :prop="col.key"
          :min-width="col.width || 120"
          show-overflow-tooltip
          sortable
          ><template #default="{ row }"
            ><div v-if="col.key === 'approvalStatus'" class="approval-cell">
              <StatusTag :status="approvalLabel(row)" :approval-code="approvalStatusOf(row)" />
              <small v-if="progressLabel(row)">{{ progressLabel(row) }}</small>
            </div>
            <span v-else-if="col.key === 'documentType'">{{
              pageByKey[String(row.documentType)]?.title || '—'
            }}</span>
            <StatusTag v-else-if="col.format === 'status'" :status="String(row[col.key] || '')" /><span
              v-else-if="col.format === 'money'"
              >{{ money(row[col.key]) }}</span
            ><span v-else-if="col.format === 'number'">{{ number(row[col.key]) }}</span
            ><el-button v-else-if="col.key === 'code'" type="primary" link @click="show(row)">{{
              row[col.key]
            }}</el-button
            ><span v-else>{{ row[col.key] ?? '—' }}</span></template
          ></el-table-column
        ><el-table-column fixed="right" label="操作" :width="hasApproval && businessMock ? 200 : 124"
          ><template #default="{ row }"
            ><el-button type="primary" link @click="show(row)">详情</el-button
            ><el-button
              v-for="action in actionsFor(row)"
              :key="action"
              :type="action === 'reject' ? 'danger' : 'primary'"
              link
              :disabled="approving"
              @click="act(row, action)"
              >{{ actionLabels[action] }}</el-button
            ><el-button
              v-if="isMaster && auth.can(`${page.key}:edit`) && (isMock || page.key !== 'tenants')"
              type="primary"
              link
              @click="editRow(row)"
              >编辑</el-button
            ></template
          ></el-table-column
        ></el-table
      >
      <div class="pagination">
        <span class="muted">共 {{ total }} 条记录</span
        ><el-pagination
          v-model:current-page="filter.pageNum"
          v-model:page-size="filter.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="sizes, prev, pager, next, jumper"
          @current-change="load"
        />
      </div>
    </section>
    <el-drawer v-model="drawer" :title="page.title + '详情'" size="min(540px, 100vw)"
      ><template v-if="detail"
        ><div class="detail-title">
          <h2>{{ detail.code }}</h2>
          <StatusTag :status="String(detail.status)" />
        </div>
        <el-descriptions :column="1" border
          ><el-descriptions-item v-for="column in columns" :key="column.key" :label="column.label">{{
            column.key === 'approvalStatus'
              ? approvalLabel(detail)
              : column.key === 'documentType'
                ? pageByKey[String(detail.documentType)]?.title || '—'
                : column.format === 'money'
                  ? money(detail[column.key])
                  : (detail[column.key] ?? '—')
          }}</el-descriptions-item></el-descriptions
        ><template v-if="isDocument && detailProgress">
          <h3 class="section-caption">
            审批进度 <small>流程 V{{ detailProgress.plan.version }} · 第 {{ detailProgress.round }} 轮</small>
          </h3>
          <div class="approval-steps">
            <div
              v-for="(stage, index) in detailProgress.plan.stages"
              :key="index"
              class="approval-step"
              :class="{
                done: index < detailProgress.completed,
                current:
                  index === detailProgress.completed &&
                  ['PENDING', 'IN_REVIEW'].includes(approvalStatusOf(detail)),
              }"
            >
              <span>{{ index + 1 }}</span>
              <div>
                <b>{{ stage.name }}</b
                ><small>{{ stage.roleName || '有该单据审核权限的账号' }}</small>
              </div>
              <AppIcon v-if="index < detailProgress.completed" name="check" :size="18" />
              <small
                v-else-if="
                  index === detailProgress.completed &&
                  ['PENDING', 'IN_REVIEW'].includes(approvalStatusOf(detail))
                "
                >待处理</small
              >
            </div>
          </div>
          <h3 class="section-caption">审批记录</h3>
          <el-timeline v-if="detailProgress.events.length">
            <el-timeline-item
              v-for="(record, index) in detailProgress.events"
              :key="index"
              :timestamp="new Date(record.time).toLocaleString('zh-CN', { hour12: false })"
              :type="
                record.action === 'approve' ? 'success' : record.action === 'reject' ? 'danger' : 'primary'
              "
            >
              <b
                >{{ record.actorName }} · {{ record.stageName ? record.stageName + ' · ' : ''
                }}{{ eventLabels[record.action] }}</b
              >
              <p v-if="record.comment">{{ record.comment }}</p>
              <small>第 {{ record.round }} 轮</small>
            </el-timeline-item>
          </el-timeline>
          <el-timeline v-else>
            <el-timeline-item timestamp="创建单据" type="primary"
              >{{ detail.applicant }} 提交单据</el-timeline-item
            >
            <el-timeline-item
              :timestamp="String(detail.approvedAt || '')"
              :type="approvalStatusOf(detail) === 'APPROVED' ? 'success' : 'warning'"
            >
              {{ detail.approvedBy ? detail.approvedBy + ' · ' : '' }}{{ approvalLabel(detail) }}
            </el-timeline-item>
          </el-timeline>
          <el-button
            v-for="action in actionsFor(detail)"
            :key="action"
            :type="action === 'reject' ? 'danger' : 'primary'"
            :loading="approving"
            @click="act(detail, action)"
          >
            {{ actionLabels[action] }}
          </el-button>
        </template></template
      ></el-drawer
    >
    <el-dialog v-model="editor" :title="page.title + '维护'" width="min(540px,90vw)"
      ><el-form label-position="top"
        ><el-form-item label="编码" required><el-input v-model="edit.code" /></el-form-item
        ><el-form-item label="名称" required><el-input v-model="edit.name" /></el-form-item
        ><el-form-item label="分类"><el-input v-model="edit.category" /></el-form-item
        ><el-form-item label="说明"><el-input v-model="edit.detail" type="textarea" :rows="3" /></el-form-item
        ><el-form-item label="状态"
          ><el-radio-group v-model="edit.status"
            ><el-radio value="已启用">启用</el-radio><el-radio value="已停用">停用</el-radio></el-radio-group
          ></el-form-item
        ></el-form
      ><template #footer
        ><el-button @click="editor = false">取消</el-button
        ><el-button :loading="saving" type="primary" @click="save">保存</el-button></template
      ></el-dialog
    >
  </div>
</template>
<style scoped>
.approval-cell {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}
.approval-cell small {
  white-space: nowrap;
  font-size: 11px;
  color: var(--muted);
}
.section-caption small {
  font-weight: 400;
  margin-left: 8px;
}
.approval-steps {
  display: grid;
  gap: 8px;
  margin-bottom: 16px;
}
.approval-step {
  display: flex;
  align-items: center;
  gap: 10px;
  border: 1px solid var(--line);
  border-radius: 9px;
  padding: 10px 12px;
  color: var(--muted);
}
.approval-step > span {
  width: 25px;
  height: 25px;
  border-radius: 50%;
  background: #edf1f7;
  display: grid;
  place-items: center;
  flex: none;
}
.approval-step > div {
  flex: 1;
  display: grid;
  gap: 3px;
}
.approval-step.done {
  color: #008b72;
  background: #f0faf5;
}
.approval-step.current {
  background: #edf3ff;
  color: var(--blue);
  border-color: #c3d4ff;
}
</style>
