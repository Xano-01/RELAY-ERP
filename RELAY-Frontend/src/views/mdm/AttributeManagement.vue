<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { mdmApi, type MdmRow } from '@/api/mdm'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'

const auth = useAuthStore()
const types = ref<MdmRow[]>([])
const values = ref<MdmRow[]>([])
const selected = ref('')
const query = ref('')
const loading = ref(false)
const saving = ref(false)
const dialog = ref(false)
const editingValue = ref(false)
const form = ref({ id: '', code: '', name: '', enabled: true, remark: '', version: 0, attributeId: '' })
const selectedType = computed(() => types.value.find((type) => type.id === selected.value))
const filtered = computed(() =>
  types.value.filter((type) => type.name.toLowerCase().includes(query.value.toLowerCase())),
)
const children = computed(() => values.value.filter((row) => row.attributeId === selected.value))
const can = (action: string) => auth.can('attributes:' + action)
function notify(error: unknown) {
  ElMessage.error(error instanceof Error ? error.message : '操作失败')
}
async function load() {
  loading.value = true
  try {
    const result = await mdmApi.references('attributes')
    types.value = result.attributes || []
    values.value = result['attribute-values'] || []
    if (!types.value.some((row) => row.id === selected.value)) selected.value = types.value[0]?.id || ''
  } catch (error) {
    notify(error)
  } finally {
    loading.value = false
  }
}
function open(value: boolean, row?: MdmRow) {
  editingValue.value = value
  form.value = {
    id: row?.id || '',
    code: row?.code || (value ? 'VALUE-' : 'ATTR-') + crypto.randomUUID().slice(0, 12).toUpperCase(),
    name: row?.name || '',
    enabled: row?.enabled ?? true,
    remark: String(row?.remark || ''),
    version: row?.version || 0,
    attributeId: value ? selected.value : '',
  }
  dialog.value = true
}
async function save() {
  if (saving.value) return
  if (!form.value.name.trim()) return ElMessage.warning('请输入名称')
  saving.value = true
  try {
    await mdmApi.save(
      editingValue.value ? 'attributeValues' : 'attributes',
      { ...form.value, name: form.value.name.trim() },
      form.value.id || undefined,
    )
    dialog.value = false
    ElMessage.success('保存成功')
    await load()
    if (!editingValue.value && !form.value.id)
      selected.value = types.value.find((row) => row.code === form.value.code)?.id || selected.value
  } catch (error) {
    notify(error)
  } finally {
    saving.value = false
  }
}
async function remove(row: MdmRow, value: boolean) {
  try {
    await ElMessageBox.confirm(`删除「${row.name}」？`, '确认删除', {
      type: 'warning',
      confirmButtonText: '删除',
    })
  } catch {
    return
  }
  try {
    await mdmApi.remove(value ? 'attributeValues' : 'attributes', row.id, row.version)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    notify(error)
  }
}
onMounted(load)
</script>

<template>
  <div class="stack">
    <div class="page-heading">
      <div>
        <h1>辅助属性</h1>
        <p>基础资料 / 辅助属性</p>
      </div>
      <div class="heading-actions">
        <el-button @click="load"><AppIcon name="Refresh" /> 刷新</el-button>
        <el-button v-if="can('create')" type="primary" @click="open(false)"
          ><AppIcon name="Plus" /> 新增属性</el-button
        >
      </div>
    </div>
    <div class="system-two-column" v-loading="loading">
      <section class="panel dictionary-types">
        <div class="panel-heading">
          <h2>属性目录</h2>
          <small>{{ types.length }} 项</small>
        </div>
        <div class="dictionary-search"><el-input v-model="query" clearable placeholder="搜索属性名称" /></div>
        <button
          v-for="type in filtered"
          :key="type.id"
          class="dictionary-type"
          :class="{ active: selected === type.id }"
          @click="selected = type.id"
        >
          <span class="attribute-name"
            ><AppIcon name="folder" :size="17" /><b>{{ type.name }}</b></span
          >
          <el-tag :type="type.enabled ? 'success' : 'info'" size="small">{{
            type.enabled ? '启用' : '停用'
          }}</el-tag>
        </button>
        <el-empty v-if="!filtered.length" :image-size="70" description="暂无属性" />
      </section>
      <section class="panel">
        <div class="panel-heading">
          <div>
            <h2>{{ selectedType?.name || '属性值' }}</h2>
            <small>{{ children.length }} 个属性值</small>
          </div>
          <div v-if="selectedType" class="heading-actions">
            <el-button v-if="can('edit')" @click="open(false, selectedType)">编辑属性</el-button>
            <el-button v-if="can('delete')" type="danger" plain @click="remove(selectedType, false)"
              >删除属性</el-button
            >
            <el-button v-if="can('create')" type="primary" @click="open(true)"
              ><AppIcon name="Plus" /> 新增属性值</el-button
            >
          </div>
        </div>
        <el-table :data="children" row-key="id" stripe empty-text="暂无属性值">
          <el-table-column prop="name" label="属性值" min-width="180" />
          <el-table-column prop="remark" label="备注" min-width="160" />
          <el-table-column label="状态" width="100"
            ><template #default="{ row }"
              ><el-tag :type="row.enabled ? 'success' : 'info'">{{
                row.enabled ? '启用' : '停用'
              }}</el-tag></template
            ></el-table-column
          >
          <el-table-column label="操作" width="145" v-if="can('edit') || can('delete')"
            ><template #default="{ row }"
              ><el-button v-if="can('edit')" link type="primary" @click="open(true, row)">编辑</el-button
              ><el-button v-if="can('delete')" link type="danger" @click="remove(row, true)"
                >删除</el-button
              ></template
            ></el-table-column
          >
        </el-table>
      </section>
    </div>
    <el-dialog
      v-model="dialog"
      :title="(form.id ? '编辑' : '新增') + (editingValue ? '属性值' : '辅助属性')"
      width="520px"
    >
      <el-form label-position="top">
        <el-form-item label="名称" required><el-input v-model="form.name" :maxlength="120" /></el-form-item>
        <el-form-item label="启用状态"><el-switch v-model="form.enabled" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer
        ><el-button @click="dialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="save">保存</el-button></template
      >
    </el-dialog>
  </div>
</template>

<style scoped>
.attribute-name {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.attribute-name b {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
