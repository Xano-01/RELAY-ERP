<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dictApi, type DictType, type DictItem } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'
import DeleteContextMenu from '@/components/DeleteContextMenu.vue'
const auth = useAuthStore(),
  types = ref<DictType[]>([]),
  items = ref<DictItem[]>([]),
  selected = ref(''),
  query = ref(''),
  busy = ref(false),
  saving = ref(false),
  typeDialog = ref(false),
  itemDialog = ref(false)
const selectedType = computed(() => types.value.find((type) => type.id === selected.value))
const filtered = computed(() =>
  types.value.filter((type) => `${type.name} ${type.code}`.toLowerCase().includes(query.value.toLowerCase())),
)
const writable = computed(() => auth.can('dictionary:edit'))
const deleting = ref(false)
const contextMenu = ref<InstanceType<typeof DeleteContextMenu>>()
const contextType = ref<DictType>()
function showContext(event: MouseEvent, type: DictType) {
  if (!writable.value) return
  contextType.value = type
  contextMenu.value?.open(event, type.deletable === true ? '' : '业务依赖的字典不可删除')
}
const deletable = computed(() => writable.value && selectedType.value?.deletable === true)
const typeForm = ref<DictType>({ id: '', code: '', name: '', remark: '', enabled: true, version: 0 })
const itemForm = ref<DictItem>({
  id: '',
  typeId: '',
  value: '',
  label: '',
  sortOrder: 0,
  enabled: true,
  version: 0,
})
let itemSequence = 0
function notify(error: unknown) {
  ElMessage.error(error instanceof Error ? error.message : '操作失败')
}
async function choose(id: string) {
  selected.value = id
  const seq = ++itemSequence
  try {
    const result = await dictApi.items(id)
    if (seq === itemSequence) items.value = result
  } catch (error) {
    notify(error)
  }
}
async function load() {
  busy.value = true
  try {
    types.value = await dictApi.types()
    const id = types.value.find((type) => type.id === selected.value)?.id || types.value[0]?.id
    if (id) await choose(id)
    else {
      selected.value = ''
      items.value = []
    }
  } catch (error) {
    notify(error)
  } finally {
    busy.value = false
  }
}
function editType(type?: DictType) {
  typeForm.value = type ? { ...type } : { id: '', code: '', name: '', remark: '', enabled: true, version: 0 }
  typeDialog.value = true
}
function editItem(item?: DictItem) {
  if (!selected.value) return
  itemForm.value = item
    ? { ...item }
    : {
        id: '',
        typeId: selected.value,
        value: '',
        label: '',
        sortOrder: items.value.length * 10,
        enabled: true,
        version: 0,
      }
  itemDialog.value = true
}
async function saveType() {
  if (!typeForm.value.code.trim() || !typeForm.value.name.trim()) {
    ElMessage.warning('请输入字典编码与名称')
    return
  }
  saving.value = true
  try {
    const result = await dictApi.saveType(typeForm.value)
    typeDialog.value = false
    selected.value = result.id
    ElMessage.success('字典类型已保存')
    await load()
  } catch (error) {
    notify(error)
  } finally {
    saving.value = false
  }
}
async function saveItem() {
  if (!itemForm.value.value.trim() || !itemForm.value.label.trim()) {
    ElMessage.warning('请输入字典值与显示名称')
    return
  }
  saving.value = true
  try {
    await dictApi.saveItem(itemForm.value)
    itemDialog.value = false
    ElMessage.success('字典项已保存')
    await choose(selected.value)
  } catch (error) {
    notify(error)
  } finally {
    saving.value = false
  }
}
async function toggle(item: DictItem) {
  try {
    await dictApi.saveItem({ ...item, enabled: !item.enabled })
    await choose(selected.value)
    ElMessage.success('字典项状态已更新')
  } catch (error) {
    notify(error)
  }
}
async function remove(type: DictType, item?: DictItem) {
  if (deleting.value) return
  try {
    await ElMessageBox.confirm(
      item ? `删除字典项「${item.label}」？` : `删除字典「${type.name}」及其全部字典项？`,
      '确认删除',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  deleting.value = true
  try {
    if (item) {
      await dictApi.deleteItem(item.id, item.version)
      if (selected.value === type.id) await choose(type.id)
    } else {
      await dictApi.deleteType(type.id, type.version)
      await load()
    }
    ElMessage.success('已删除')
  } catch (error) {
    notify(error)
  } finally {
    deleting.value = false
  }
}
onMounted(load)
</script>
<template>
  <div class="stack">
    <div class="page-heading">
      <div>
        <h1>数据字典</h1>
        <p>公共字典类型、选项、启停状态与引用值管理</p>
      </div>
      <div class="heading-actions">
        <el-button @click="load"><AppIcon name="Refresh" /> 刷新</el-button
        ><el-button v-if="writable" type="primary" @click="editType()"
          ><AppIcon name="Plus" /> 新增字典类型</el-button
        >
      </div>
    </div>
    <div class="system-two-column">
      <section class="panel dictionary-types">
        <div class="panel-heading">
          <h2>字典类型</h2>
          <small>{{ types.length }} 项</small>
        </div>
        <div class="dictionary-search"><el-input v-model="query" placeholder="搜索字典" clearable /></div>
        <button
          v-for="type in filtered"
          :key="type.id"
          :class="['dictionary-type', { active: type.id === selected }]"
          @click="choose(type.id)"
          @contextmenu.prevent="showContext($event, type)"
        >
          <div>
            <b>{{ type.name }}</b><small>{{ type.code }}</small>
          </div>
          <el-tag :type="type.enabled ? 'success' : 'info'" size="small">{{
            type.enabled ? '启用' : '停用'
          }}</el-tag>
        </button>
      </section>
      <section class="panel" v-loading="busy">
        <div class="panel-heading">
          <div>
            <h2>{{ selectedType?.name || '字典项' }}</h2>
            <small>{{ selectedType?.code }} · {{ items.length }} 项</small>
          </div>
          <div class="heading-actions" v-if="selectedType && writable">
            <el-button @click="editType(selectedType)">编辑类型</el-button
            ><el-button
              v-if="deletable"
              type="danger"
              plain
              :disabled="deleting"
              @click="remove(selectedType)"
              >删除类型</el-button
            ><el-button type="primary" @click="editItem()"><AppIcon name="Plus" /> 新增字典项</el-button>
          </div>
        </div>
        <el-table :data="items" stripe
          ><el-table-column prop="label" label="显示名称" min-width="150" /><el-table-column
            prop="value"
            label="字典值"
            min-width="160"
          /><el-table-column prop="sortOrder" label="排序" width="90" /><el-table-column
            label="状态"
            width="100"
            ><template #default="{ row }"
              ><el-tag :type="row.enabled ? 'success' : 'info'">{{
                row.enabled ? '启用' : '停用'
              }}</el-tag></template
            ></el-table-column
          ><el-table-column v-if="writable" label="操作" :width="deletable ? 200 : 150"
            ><template #default="{ row }"
              ><el-button link type="primary" @click="editItem(row)">编辑</el-button
              ><el-button link :type="row.enabled ? 'danger' : 'success'" @click="toggle(row)">{{
                row.enabled ? '停用' : '启用'
              }}</el-button
              ><el-button
                v-if="deletable && selectedType"
                link
                type="danger"
                :disabled="deleting"
                @click="remove(selectedType, row)"
                >删除</el-button
              ></template
            ></el-table-column
          ></el-table
        >
      </section>
    </div>
    <DeleteContextMenu ref="contextMenu" @remove="contextType && remove(contextType)" />
    <el-dialog
      v-model="typeDialog"
      :title="typeForm.id ? '编辑字典类型' : '新增字典类型'"
      width="min(520px,94vw)"
      ><el-form label-position="top"
        ><el-form-item label="字典编码" required
          ><el-input v-model="typeForm.code" :disabled="Boolean(typeForm.id)" /></el-form-item
        ><el-form-item label="字典名称" required><el-input v-model="typeForm.name" /></el-form-item
        ><el-form-item label="说明"
          ><el-input v-model="typeForm.remark" type="textarea" :rows="3" /></el-form-item
        ><el-form-item label="启用状态"><el-switch v-model="typeForm.enabled" /></el-form-item></el-form
      ><template #footer
        ><el-button @click="typeDialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="saveType">保存</el-button></template
      ></el-dialog
    >
    <el-dialog v-model="itemDialog" :title="itemForm.id ? '编辑字典项' : '新增字典项'" width="min(520px,94vw)"
      ><el-form label-position="top"
        ><el-form-item label="字典值" required
          ><el-input v-model="itemForm.value" :disabled="Boolean(itemForm.id)" /></el-form-item
        ><el-form-item label="显示名称" required><el-input v-model="itemForm.label" /></el-form-item
        ><el-form-item label="排序"><el-input-number v-model="itemForm.sortOrder" :min="0" /></el-form-item
        ><el-form-item label="启用状态"><el-switch v-model="itemForm.enabled" /></el-form-item></el-form
      ><template #footer
        ><el-button @click="itemDialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="saveItem">保存</el-button></template
      ></el-dialog
    >
  </div>
</template>
