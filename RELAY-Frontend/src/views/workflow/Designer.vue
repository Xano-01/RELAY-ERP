<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import LogicFlow from '@logicflow/core'
import '@logicflow/core/lib/style/index.css'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { allPages } from '@/router/menu'
import { businessMock } from '@/api/http'
import { getApprovalRule, publishApprovalRule, workflowRoleOptions } from '@/api/records'
import type { ApprovalPlan, ApprovalStage } from '@/api/approval'
import type { Role } from '@/api/system'
import AppIcon from '@/components/AppIcon.vue'

const auth = useAuthStore()
const canEdit = computed(() => businessMock && auth.can('flow:edit'))
const documents = computed(() =>
  allPages.filter((page) => page.kind === 'document' && page.prefix && auth.canAccess(page.key)),
)
const documentKey = ref('')
const published = ref<ApprovalPlan>()
const stages = ref<ApprovalStage[]>([])
const roles = ref<Role[]>([])
const loading = ref(false)
const saving = ref(false)
const canvas = ref<HTMLElement>()
let graph: LogicFlow | undefined
let observer: ResizeObserver | undefined

const availableRoles = computed(() =>
  roles.value.filter(
    (role) =>
      role.enabled &&
      role.grants.includes('page-' + documentKey.value) &&
      role.grants.includes('button-' + documentKey.value + '-approve'),
  ),
)
const changed = computed(() => JSON.stringify(stages.value) !== JSON.stringify(published.value?.stages))
const graphHeight = computed(() => Math.max(430, (stages.value.length + 2) * 85 + 50))

function loadRule(key: string) {
  if (!auth.identity || !businessMock || !key) return
  documentKey.value = key
  published.value = getApprovalRule(auth.identity, key)
  stages.value = published.value.stages.map((stage) => ({ ...stage }))
}
function draw() {
  if (!graph || !canvas.value || !documentKey.value) return
  const x = Math.max(145, canvas.value.clientWidth / 2)
  const nodes = [
    { id: 'start', type: 'circle', x, y: 45, text: '开始', properties: { r: 24 } },
    ...stages.value.map((stage, index) => ({
      id: 'stage-' + index,
      type: 'rect',
      x,
      y: 130 + index * 85,
      text: stage.name.trim() || '审批节点 ' + (index + 1),
      properties: { width: 180, height: 48, radius: 8 },
    })),
    { id: 'end', type: 'circle', x, y: 130 + stages.value.length * 85, text: '结束', properties: { r: 24 } },
  ]
  graph.render({
    nodes,
    edges: nodes
      .slice(1)
      .map((node, index) => ({ type: 'polyline', sourceNodeId: nodes[index].id, targetNodeId: node.id })),
  })
}
function setRole(index: number, roleId: string) {
  const role = availableRoles.value.find((item) => item.id === roleId)
  stages.value[index] = { name: stages.value[index].name, roleId: role?.id, roleName: role?.name }
}
function addStage() {
  if (stages.value.length < 5) stages.value.push({ name: '第 ' + (stages.value.length + 1) + ' 级审批' })
}
async function publish() {
  if (!auth.identity || !canEdit.value || saving.value || !documentKey.value) return
  if (
    stages.value.some(
      (stage) =>
        !stage.name.trim() ||
        (stage.roleId && !availableRoles.value.some((role) => role.id === stage.roleId)),
    )
  ) {
    ElMessage.warning('请填写节点名称并选择具有该单据审核权限的有效角色')
    return
  }
  try {
    await ElMessageBox.confirm(
      '配置将用于之后提交或重新提交的单据，正在审批的单据继续按原版本执行。',
      '发布审批流程',
      { type: 'info', confirmButtonText: '发布', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  saving.value = true
  try {
    const plan = await publishApprovalRule(auth.identity, documentKey.value, stages.value)
    published.value = plan
    stages.value = plan.stages.map((stage) => ({ ...stage }))
    ElMessage.success('审批流程已发布 V' + plan.version)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '发布失败')
  } finally {
    saving.value = false
  }
}
watch(
  () => stages.value.map((stage) => stage.name),
  async () => {
    await nextTick()
    graph?.resize()
    draw()
  },
)
onMounted(async () => {
  if (!businessMock) return
  loadRule(documents.value.find((page) => page.key === 'payReq')?.key || documents.value[0]?.key || '')
  await nextTick()
  if (canvas.value) {
    graph = new LogicFlow({ container: canvas.value, grid: true, isSilentMode: true })
    graph.setTheme({
      circle: { fill: '#edf4ff', stroke: '#80aafb', strokeWidth: 1.5 },
      rect: { fill: '#f1f6ff', stroke: '#6b96ef', strokeWidth: 1.5 },
      polyline: { stroke: '#7899d0', strokeWidth: 1.5 },
    })
    draw()
    observer = new ResizeObserver(() => {
      graph?.resize()
      draw()
    })
    observer.observe(canvas.value)
  }
  loading.value = true
  try {
    roles.value = await workflowRoleOptions()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '审批角色加载失败')
  } finally {
    loading.value = false
  }
})
onBeforeUnmount(() => {
  observer?.disconnect()
  graph?.destroy()
})
</script>
<template>
  <div class="stack">
    <div class="page-heading">
      <div>
        <h1>工作流设计</h1>
        <p>按单据配置顺序审批节点和处理角色</p>
      </div>
      <div class="heading-actions">
        <el-button v-if="changed" :disabled="saving" @click="loadRule(documentKey)">恢复已发布版本</el-button>
        <el-button
          v-if="canEdit"
          type="primary"
          :disabled="!changed || !documentKey || loading"
          :loading="saving"
          @click="publish"
        >
          <AppIcon name="check" :size="16" /> 发布流程
        </el-button>
      </div>
    </div>
    <el-alert v-if="!businessMock" type="info" title="正式业务审批服务尚未接入" :closable="false" />
    <section v-else-if="documents.length" class="panel approval-designer">
      <aside class="approval-config">
        <el-form label-position="top" :disabled="saving">
          <el-form-item label="单据类型">
            <el-select :model-value="documentKey" filterable @change="loadRule">
              <el-option
                v-for="page in documents"
                :key="page.key"
                :value="page.key"
                :label="page.group + ' / ' + page.title"
              />
            </el-select>
          </el-form-item>
          <div class="version-line">
            <el-tag effect="light">已发布 V{{ published?.version }}</el-tag
            ><small v-if="changed">有未发布的修改</small>
          </div>
          <div class="node-list">
            <section v-for="(stage, index) in stages" :key="index" class="node-config">
              <header>
                <b
                  ><span>{{ index + 1 }}</span> 审批节点</b
                ><el-button
                  v-if="canEdit && stages.length > 1"
                  link
                  type="danger"
                  @click="stages.splice(index, 1)"
                  >移除</el-button
                >
              </header>
              <el-form-item label="节点名称"
                ><el-input v-model="stage.name" maxlength="30" :disabled="!canEdit"
              /></el-form-item>
              <el-form-item label="审批角色">
                <el-select
                  :model-value="stage.roleId || 'ANY'"
                  :loading="loading"
                  :disabled="!canEdit"
                  filterable
                  @change="(value: string) => setRole(index, value)"
                >
                  <el-option label="任意有该单据审核权限的账号" value="ANY" />
                  <el-option
                    v-for="role in availableRoles"
                    :key="role.id"
                    :value="role.id"
                    :label="role.name"
                  />
                  <el-option
                    v-if="stage.roleId && !availableRoles.some((role) => role.id === stage.roleId)"
                    :label="stage.roleName + '（不可用）'"
                    :value="stage.roleId"
                    disabled
                  />
                </el-select>
              </el-form-item>
            </section>
          </div>
          <el-button v-if="canEdit && stages.length < 5" class="add-stage" @click="addStage"
            ><AppIcon name="plus" :size="16" /> 添加下一级审批</el-button
          >
        </el-form>
      </aside>
      <div class="approval-preview">
        <div class="panel-heading">
          <h2>审批流程</h2>
          <small>{{ stages.length }} 级顺序审批</small>
        </div>
        <div ref="canvas" :style="{ height: graphHeight + 'px' }" class="approval-graph" />
        <div class="preview-note">
          每一级需由符合角色和单据审核权限的账号处理。同一审批轮次中，提交人不能审核，已通过上一级的账号不能重复审核下一级。
        </div>
      </div>
    </section>
    <el-empty v-else description="暂无可配置的单据" />
  </div>
</template>
<style scoped>
.approval-designer {
  display: grid;
  grid-template-columns: minmax(330px, 400px) minmax(0, 1fr);
}
.approval-config {
  padding: 20px;
  border-right: 1px solid var(--line);
}
.approval-preview {
  min-width: 0;
}
.version-line {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}
.node-list {
  display: grid;
  gap: 13px;
}
.node-config {
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 12px 14px;
}
.node-config header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.node-config header span {
  display: inline-grid;
  place-items: center;
  background: #edf3ff;
  color: var(--blue);
  width: 25px;
  height: 25px;
  border-radius: 6px;
  margin-right: 7px;
}
.node-config .el-form-item:last-child {
  margin-bottom: 0;
}
.add-stage {
  width: 100%;
  margin-top: 14px;
  border-style: dashed;
  color: var(--blue);
}
.approval-graph {
  width: 100%;
  min-width: 0;
}
.approval-preview .panel-heading {
  border-bottom: 1px solid var(--line);
}
.preview-note {
  margin: 16px 20px 20px;
  background: #f5f7fc;
  padding: 12px 16px;
  border-radius: 8px;
  color: var(--muted);
  line-height: 1.65;
}
@media (max-width: 1000px) {
  .approval-designer {
    grid-template-columns: 1fr;
  }
  .approval-config {
    border-right: 0;
    border-bottom: 1px solid var(--line);
  }
}
</style>
