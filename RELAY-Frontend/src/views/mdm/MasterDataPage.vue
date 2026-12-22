<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type TreeInstance } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { pageByKey } from '@/router/menu'
import {
  mdmApi,
  isMdmCategory,
  type MdmKey,
  type MdmRow,
  type MdmQuery,
  type MdmReferences,
  type MdmCategoryTree,
  type UnitLine,
} from '@/api/mdm'
import { dictApi, type DictItem } from '@/api/system'
import { definitions, type Field } from './definitions'
import { buildCategoryTree, type CategoryNode } from './categoryTree'
import AppIcon from '@/components/AppIcon.vue'
import ProductAttributeEditor from './ProductAttributeEditor.vue'

const route = useRoute(),
  auth = useAuthStore()
const key = computed(() => String(route.meta.pageKey) as MdmKey)
const page = computed(() => pageByKey[key.value])
const definition = computed(() => definitions[key.value])
const rows = ref<MdmRow[]>([]),
  total = ref(0),
  loading = ref(false),
  error = ref('')
const dictionaries = ref<Record<string, DictItem[]>>({}),
  references = ref<MdmReferences>({})
const metadataLoading = ref(false)
const filter = reactive<MdmQuery>({
  keyword: '',
  status: '',
  categoryId: '',
  pageNum: 1,
  pageSize: 20,
})
const editing = ref(false),
  readonly = ref(false),
  saving = ref(false),
  id = ref('')
const form = reactive<Record<string, unknown>>({})
const units = ref<UnitLine[]>([])
const productAttributeTypeIds = ref<string[]>([])
const imageFile = ref<File>()
const imageInput = ref<HTMLInputElement>()
const imageObjectUrl = ref('')
const imageRemoved = ref(false)
const productImage = computed(
  () => imageObjectUrl.value || (imageRemoved.value ? '' : String(form.imageUrl || '')),
)
const attributeTypes = computed(() => references.value.attributes || [])
function clearImagePreview() {
  if (imageObjectUrl.value) URL.revokeObjectURL(imageObjectUrl.value)
  imageObjectUrl.value = ''
  imageFile.value = undefined
}
function chooseImage(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (
    !['image/jpeg', 'image/png', 'image/webp', 'image/gif'].includes(file.type) ||
    file.size > 5 * 1024 * 1024
  ) {
    ElMessage.warning('请选择不超过 5 MB 的 JPG、PNG、WebP 或 GIF 图片')
    return
  }
  clearImagePreview()
  imageFile.value = file
  imageObjectUrl.value = URL.createObjectURL(file)
  imageRemoved.value = false
}
function removeImage() {
  clearImagePreview()
  imageRemoved.value = true
}
watch(editing, (value) => {
  if (!value) clearImagePreview()
})
onBeforeUnmount(clearImagePreview)
const importing = ref(false),
  upload = ref<HTMLInputElement>()
const partner = computed(() => key.value === 'providers' || key.value === 'customers')
const categorySource = computed(() => (key.value === 'providers' ? 'supplierTypes' : 'clientTypes'))
const categoryPage = computed(() => isMdmCategory(key.value))
const categoryData = ref<MdmCategoryTree>({ categories: [], members: [] })
const treeLoading = ref(false)
const treeError = ref('')
const treeKeyword = ref('')
const treeRef = ref<TreeInstance>()
const selectedCategory = computed(() =>
  categoryData.value.categories.find((item) => item.id === filter.parentId),
)
const categoryRoot = computed<CategoryNode[]>(() => [
  {
    id: 'category-root',
    label: '全部分类',
    code: '',
    enabled: true,
    kind: 'root',
    children: buildCategoryTree(categoryData.value.categories, categoryData.value.members),
  },
])
const parentOptions = computed(() => {
  function available(nodes: CategoryNode[]): (CategoryNode & { disabled: boolean })[] {
    return nodes
      .filter((node) => node.id !== id.value)
      .map((node) => ({
        ...node,
        disabled: !node.enabled && node.id !== form.parentId,
        children: available(node.children),
      }))
  }
  return available(buildCategoryTree(categoryData.value.categories))
})
let treeRequest = 0
function filterCategoryNode(keyword: string, node: CategoryNode) {
  return `${node.label} ${node.code}`.toLowerCase().includes(keyword.trim().toLowerCase())
}
watch(treeKeyword, (value) => treeRef.value?.filter(value))
const fields = computed(() => definition.value.sections.flatMap((section) => section.fields))
const can = (action: string) => auth.can(key.value + ':' + action)
const deleting = ref('')
let generation = 0
const singleUnits = computed(() => references.value['single-units'] || [])
const conversionOptions = computed(() =>
  singleUnits.value.filter((unit) => unit.enabled && unit.code !== form.baseUnit),
)
const baseUnitLabel = computed(
  () =>
    singleUnits.value.find((unit) => unit.code === form.baseUnit)?.name ||
    String(form.baseLabel || '换算基准单位'),
)
function conversionUnit(line: UnitLine) {
  return (
    singleUnits.value.find((unit) => unit.code === line.unitCode) ??
    singleUnits.value.find((unit) => unit.name === line.unitLabel || unit.name === line.unitCode)
  )
}
function conversionValue(line: UnitLine) {
  return conversionUnit(line)?.code || line.unitCode || line.unitLabel
}
function conversionAllowsDecimal(line: UnitLine) {
  const allowed = conversionUnit(line)?.allowDecimal
  return allowed !== false && allowed !== 0
}
function unitQuantity(line: UnitLine) {
  if (line.unitsPerBase !== undefined && line.unitsPerBase !== null) return line.unitsPerBase
  if (!line.factor) return undefined
  const ratio = Number((1 / line.factor).toFixed(12))
  const integer = Math.round(ratio)
  if (!conversionAllowsDecimal(line) && integer > 0 && Number((1 / integer).toFixed(12)) === line.factor)
    return integer
  return ratio
}
function selectConversionUnit(line: UnitLine, code: string) {
  const selected = conversionOptions.value.find((unit) => unit.code === code)
  if (!selected) return
  line.unitCode = selected.code
  line.unitLabel = selected.name
  const quantity = unitQuantity(line)
  if (!conversionAllowsDecimal(line) && quantity !== undefined && !Number.isInteger(quantity)) {
    line.unitsPerBase = undefined
    line.factor = 0
    ElMessage.info('该计量单位不允许小数，请输入整数换算数量')
  }
}
function preventDecimalKey(event: KeyboardEvent, line: UnitLine) {
  if (!conversionAllowsDecimal(line) && ['.', ',', 'e', 'E', '+', '-'].includes(event.key))
    event.preventDefault()
}
function preventDecimalPaste(event: ClipboardEvent, line: UnitLine) {
  if (!conversionAllowsDecimal(line) && !/^\d+$/.test(event.clipboardData?.getData('text').trim() || '')) {
    event.preventDefault()
    ElMessage.warning('该计量单位只允许输入整数')
  }
}
function unitLocked(index: number) {
  return readonly.value || (Number(form.usedCount) > 0 && index < ((form.units as UnitLine[]) || []).length)
}
let queryId = 0
const message = (e: unknown) => (e instanceof Error ? e.message : '操作失败')
function dictLabel(code: string, value: unknown) {
  return dictionaries.value[code]?.find((item) => item.value === String(value))?.label || String(value ?? '—')
}
function active(row: MdmRow) {
  return row.effectiveEnabled === undefined ? row.enabled : row.effectiveEnabled === true
}
function display(row: MdmRow, column: { key: string; dict?: string; reference?: string }) {
  const value = row[column.key]
  if (column.dict) return dictLabel(column.dict, value)
  if (column.reference) {
    return (
      references.value[column.reference]?.find((option) => option.code === value)?.name ||
      String(value ?? '—')
    )
  }
  if (column.key === 'allowDecimal') return value ? '是' : '否'
  if (column.key === 'parentName' && categoryPage.value) return value ? String(value) : '一级分类'
  if (column.key === 'spec') return [row.color, row.size, row.material].filter(Boolean).join(' / ') || '—'
  if (column.key === 'attributeTypes')
    return row.attributeTypes?.map((attribute) => attribute.name).join('、') || '—'
  if (column.key === 'units')
    return (
      (row.units || [])
        .map(
          (line) =>
            '1 ' +
            row.baseLabel +
            ' = ' +
            (line.unitsPerBase ?? Number((1 / line.factor).toFixed(12))) +
            ' ' +
            (line.unitLabel || line.unitCode),
        )
        .join('；') || '—'
    )
  if (column.key === 'defaultFlag') return value ? '默认账户' : '—'
  if (column.key === 'customized') return value ? '自定义' : '系统默认'
  return value === undefined || value === null || value === '' ? '—' : String(value)
}
async function load(background = false) {
  const local = ++queryId,
    current = key.value
  loading.value = !background
  error.value = ''
  try {
    const result = await mdmApi.list(current, { ...filter })
    if (local === queryId && key.value === current) {
      rows.value = result.list
      total.value = result.total
    }
  } catch (e) {
    if (local === queryId) {
      rows.value = []
      total.value = 0
      error.value = message(e)
    }
  } finally {
    if (local === queryId) loading.value = false
  }
}
async function loadMetadata() {
  const current = ++generation,
    view = key.value
  metadataLoading.value = true
  const codes = new Set([
    'mdm_status',
    ...fields.value.filter((f) => f.kind === 'dict').map((f) => f.source!),
  ])
  try {
    const [dicts, refs] = await Promise.all([
      Promise.all([...codes].map(async (code) => [code, await dictApi.cachedOptions(code, true)] as const)),
      partner.value ? mdmApi.references(view) : Promise.resolve({}),
    ])
    if (current !== generation) return
    dictionaries.value = Object.fromEntries(dicts)
    references.value = refs
  } catch (e) {
    if (current === generation) ElMessage.error(message(e))
  } finally {
    if (current === generation) metadataLoading.value = false
  }
}
async function loadCategoryTree() {
  const current = key.value
  if (!isMdmCategory(current)) return
  const local = ++treeRequest
  treeLoading.value = true
  treeError.value = ''
  try {
    const result = await mdmApi.categoryTree(current)
    if (local !== treeRequest || current !== key.value) return
    categoryData.value = result
    await nextTick()
    treeRef.value?.filter(treeKeyword.value)
    if (filter.parentId && !result.categories.some((item) => item.id === filter.parentId)) {
      filter.parentId = undefined
      search()
    }
  } catch (e) {
    if (local === treeRequest) treeError.value = message(e)
  } finally {
    if (local === treeRequest) treeLoading.value = false
  }
}
function selectCategory(node: CategoryNode) {
  if (node.kind === 'member') {
    treeRef.value?.setCurrentKey(filter.parentId || 'category-root')
    return
  }
  filter.parentId = node.kind === 'category' ? node.id : undefined
  search()
}
async function reload() {
  dictApi.clearOptionsCache()
  await refresh()
}
async function refresh() {
  await Promise.all([loadMetadata(), load(), loadCategoryTree()])
}
watch(
  key,
  () => {
    rows.value = []
    total.value = 0
    references.value = {}
    dictionaries.value = {}
    categoryData.value = { categories: [], members: [] }
    treeError.value = ''
    treeKeyword.value = ''
    treeLoading.value = false
    treeRequest++
    editing.value = false
    importing.value = false
    Object.assign(filter, { keyword: '', status: '', categoryId: '', parentId: undefined, pageNum: 1 })
    void refresh()
  },
  { immediate: true },
)
function search() {
  filter.pageNum = 1
  void load()
}
function reset() {
  Object.assign(filter, { keyword: '', status: '', categoryId: '', pageNum: 1 })
  void load()
}
const trackingHints: Record<string, string> = {
  lotManaged: '按批次追溯同一批商品，例如食品的生产批号。',
  serialManaged: '按唯一编号追踪每一件商品，例如手机的序列号。',
}
function visibleField(field: Field) {
  return field.key !== 'unitPlanId' || !!form.multiUnit
}
function set(field: Field, value: unknown) {
  if (key.value === 'measures' && field.key === 'baseUnit' && form.baseUnit !== value) {
    units.value = []
  }
  form[field.key] = field.key === 'enabled' ? value === 'ENABLED' : value
  if (key.value === 'master' && ['baseUnit', 'multiUnit'].includes(field.key)) form.unitPlanId = ''
  if (key.value === 'master' && ['unitPlanId', 'baseUnit', 'multiUnit'].includes(field.key)) {
    form.purchaseFactor = 1
    form.salesFactor = 1
  }
}
function fieldValue(field: Field): string | number | boolean | undefined {
  const value = form[field.key]
  if (field.key === 'enabled') return value === false ? 'DISABLED' : 'ENABLED'
  if (field.kind === 'dict') return value === undefined || value === null ? '' : String(value)
  if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') return value
  return undefined
}
function dictOptions(field: Field) {
  return dictionaries.value[field.source || ''] || []
}
function refOptions(field: Field) {
  return (references.value[field.source || ''] || []).filter(
    (row) =>
      row.id !== id.value &&
      (field.key !== 'unitPlanId' || row.baseUnit === form.baseUnit) &&
      (field.referenceValue !== 'code' || row.enabled || row.code === fieldValue(field)),
  )
}
function locked(field: Field) {
  return (
    readonly.value ||
    (!!id.value && field.key === 'code') ||
    (key.value === 'numbering' && field.key === 'name') ||
    (key.value === 'measures' && Number(form.usedCount) > 0 && field.key === 'baseUnit')
  )
}
function populate(row?: MdmRow) {
  Object.keys(form).forEach((k) => delete form[k])
  for (const field of fields.value)
    form[field.key] =
      field.initial ??
      (field.kind === 'bool' ? false : field.kind === 'date' ? new Date().toLocaleDateString('sv-SE') : '')
  if (row) Object.assign(form, JSON.parse(JSON.stringify(row)))
  else if (categoryPage.value) form.parentId = filter.parentId || ''
  if (key.value === 'master') form.multiUnit = !!row?.unitPlanId
  units.value = (row?.units || []).map((unit) => ({ ...unit }))
  productAttributeTypeIds.value = [...(row?.attributeTypeIds || [])]
  clearImagePreview()
  imageRemoved.value = false
}
async function open(row?: MdmRow, view = false) {
  if (metadataLoading.value || (categoryPage.value && treeLoading.value)) return
  const needsReferences = fields.value.some((field) => field.kind === 'ref') && !partner.value
  const generationAtOpen = generation
  if (needsReferences) metadataLoading.value = true
  try {
    const current = key.value,
      [detail, refs] = await Promise.all([
        row ? mdmApi.detail(current, row.id) : undefined,
        needsReferences ? mdmApi.references(current) : undefined,
      ])
    if (current !== key.value || generationAtOpen !== generation) return
    if (refs) references.value = refs
    id.value = row?.id || ''
    readonly.value = view
    populate(detail)
    editing.value = true
  } catch (e) {
    ElMessage.error(message(e))
  } finally {
    if (needsReferences && generation === generationAtOpen) metadataLoading.value = false
  }
}
const preview = computed(() => {
  if (key.value !== 'numbering') return ''
  const date = new Date().toLocaleDateString('sv-SE').replaceAll('-', '')
  const part =
    ({ MONTH: date.slice(2, 6), DAY: date, YEAR: date.slice(0, 4), NONE: '' } as Record<string, string>)[
      String(form.period)
    ] || ''
  return (
    String(form.prefix || '') + part + String(form.nextNumber || 1).padStart(Number(form.width) || 4, '0')
  )
})
async function save() {
  const current = key.value
  for (const field of fields.value) {
    if (
      visibleField(field) &&
      field.required &&
      (form[field.key] === undefined || form[field.key] === null || form[field.key] === '')
    ) {
      ElMessage.warning('请填写' + field.label)
      return
    }
  }
  if (current === 'measures' && units.value.some((line) => !conversionValue(line))) {
    ElMessage.warning('请选择换算单位')
    return
  }
  if (current === 'measures') {
    for (const [index, line] of units.value.entries()) {
      if (unitLocked(index)) continue
      const quantity = unitQuantity(line)
      if (quantity === undefined || quantity <= 0) {
        ElMessage.warning('请输入有效的换算数量')
        return
      }
      if (!conversionAllowsDecimal(line) && !Number.isInteger(quantity)) {
        ElMessage.warning(`${line.unitLabel || line.unitCode}不允许小数，请输入整数换算数量`)
        return
      }
    }
  }
  saving.value = true
  try {
    const data = { ...form }
    if (key.value === 'measures') data.units = units.value
    if (current === 'master') {
      delete data.attributes
      delete data.attributeTypes
      data.attributeTypeIds = productAttributeTypeIds.value
      data.removeImage = imageRemoved.value
      await mdmApi.saveProduct(data, id.value || undefined, imageFile.value)
    } else await mdmApi.save(current, data, id.value || undefined)
    if (current === key.value) {
      editing.value = false
      void load(true)
      void loadCategoryTree()
    }
    ElMessage.success('保存成功')
  } catch (e) {
    ElMessage.error(message(e))
  } finally {
    saving.value = false
  }
}
async function remove(row: Pick<MdmRow, 'id' | 'name'> & { version?: number }) {
  if (deleting.value) return
  const current = key.value
  deleting.value = row.id
  try {
    const detail = row.version === undefined ? await mdmApi.detail(current, row.id) : row
    if (key.value !== current) return
    try {
      await ElMessageBox.confirm(`删除「${detail.name}」后，该资料将从列表和可选项中移除。`, '删除资料', {
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        type: 'warning',
      })
    } catch {
      return
    }
    if (key.value !== current || detail.version === undefined) return
    await mdmApi.remove(current, row.id, detail.version)
    if (current === key.value) {
      if (filter.parentId === row.id) {
        filter.parentId = selectedCategory.value?.parentId || undefined
        search()
      } else {
        if (rows.value.some((item) => item.id === row.id)) {
          rows.value = rows.value.filter((item) => item.id !== row.id)
          total.value = Math.max(0, total.value - 1)
        }
        if (!rows.value.length && filter.pageNum > 1) filter.pageNum--
        else void load(true)
      }
      void loadCategoryTree()
    }
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(message(e))
  } finally {
    deleting.value = ''
  }
}
function download(name: string, values: unknown[][]) {
  const csv = values
    .map((row) => row.map((v) => '"' + String(v ?? '').replaceAll('"', '""') + '"').join(','))
    .join('\r\n')
  const url = URL.createObjectURL(new Blob(['\ufeff', csv], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = name + '.csv'
  a.click()
  URL.revokeObjectURL(url)
}
const importFields = computed(() => [
  ...fields.value.map((f) => f.key),
  ...(key.value === 'measures' ? ['units'] : key.value === 'master' ? ['attributeTypeIds'] : []),
])
function template() {
  download(page.value.title + '导入模板', [importFields.value])
}
async function exportRows() {
  try {
    const data = await mdmApi.export(key.value, { ...filter })
    const columns = definition.value.columns
    download(page.value.title, [
      [...columns.map((c) => c.label), ...(key.value === 'numbering' ? [] : ['状态'])],
      ...data.map((row) => [
        ...columns.map((c) => display(row, c)),
        ...(key.value === 'numbering' ? [] : [dictLabel('mdm_status', active(row) ? 'ENABLED' : 'DISABLED')]),
      ]),
    ])
    ElMessage.success('导出完成')
  } catch (e) {
    ElMessage.error(message(e))
  }
}
function parseCsv(csv: string): string[][] {
  const records: string[][] = []
  let row: string[] = [],
    cell = '',
    quoted = false
  for (let i = 0; i < csv.length; i++) {
    const ch = csv[i]
    if (ch === '"') {
      if (quoted && csv[i + 1] === '"') {
        cell += '"'
        i++
      } else quoted = !quoted
    } else if (!quoted && ch === ',') {
      row.push(cell)
      cell = ''
    } else if (!quoted && (ch === '\n' || ch === '\r')) {
      if (ch === '\r' && csv[i + 1] === '\n') i++
      row.push(cell)
      records.push(row)
      row = []
      cell = ''
    } else cell += ch
  }
  if (quoted) throw new Error('CSV 引号未闭合')
  if (cell || row.length) {
    row.push(cell)
    records.push(row)
  }
  return records
}
async function importFile(event: Event) {
  const input = event.target as HTMLInputElement,
    file = input.files?.[0]
  if (!file) return
  const current = key.value
  try {
    const records = parseCsv((await file.text()).replace(/^\uFEFF/, ''))
    const headers = records.shift() || []
    const allowedHeaders =
      current === 'master' ? [...importFields.value, 'attributes', 'variants'] : importFields.value
    if (headers.some((h) => !allowedHeaders.includes(h))) throw new Error('请使用当前页面的导入模板')
    const data = records
      .filter((row) => row.some(Boolean))
      .map((row) =>
        Object.fromEntries(
          headers.map((h, i) => {
            const value = row[i] || ''
            const field = fields.value.find((f) => f.key === h)
            if (['units', 'attributeTypeIds', 'attributes', 'variants'].includes(h))
              return [h, value ? JSON.parse(value) : []]
            if (h === 'enabled' || field?.kind === 'bool')
              return [h, value ? ['true', '1', 'ENABLED', '是'].includes(value) : (field?.initial ?? false)]
            return [h, value || field?.initial || '']
          }),
        ),
      )
    await mdmApi.import(current, data)
    if (current === key.value) {
      importing.value = false
      await refresh()
    }
    ElMessage.success('导入成功')
  } catch (e) {
    ElMessage.error(message(e))
  } finally {
    input.value = ''
  }
}
</script>

<template>
  <div class="stack mdm-page">
    <div class="page-heading">
      <div>
        <h1>{{ page.title }}</h1>
        <p>基础资料 / {{ page.title }}</p>
      </div>
      <div class="heading-actions">
        <el-button v-if="can('export')" @click="exportRows"><AppIcon name="Download" /> 导出</el-button>
        <el-button v-if="can('create') && key !== 'numbering'" @click="importing = true"
          ><AppIcon name="Upload" /> 导入</el-button
        >
        <el-button
          v-if="can('create') && key !== 'numbering' && !categoryPage"
          type="primary"
          :disabled="metadataLoading"
          @click="open()"
          ><AppIcon name="Plus" /> 新增{{ page.title }}</el-button
        >
      </div>
    </div>
    <div :class="{ 'system-two-column': categoryPage }">
      <section v-if="categoryPage" class="panel dictionary-types mdm-category-panel" v-loading="treeLoading">
        <div class="panel-heading">
          <div>
            <h2>分类目录</h2>
            <small>{{ categoryData.categories.length }} 个分类</small>
          </div>
          <el-button link @click="loadCategoryTree"><AppIcon name="Refresh" :size="17" /></el-button>
        </div>
        <div class="dictionary-search">
          <el-input v-model="treeKeyword" clearable placeholder="搜索分类或档案" />
        </div>
        <el-alert v-if="treeError" :title="treeError" type="error" :closable="false" />
        <el-tree
          ref="treeRef"
          class="mdm-category-tree"
          :data="categoryRoot"
          node-key="id"
          highlight-current
          :current-node-key="filter.parentId || 'category-root'"
          :default-expanded-keys="['category-root']"
          :filter-node-method="filterCategoryNode"
          @node-click="selectCategory"
        >
          <template #default="{ data }">
            <span
              class="mdm-tree-node"
              :class="{ 'mdm-tree-member': data.kind === 'member', inactive: !data.enabled }"
              :title="data.code ? `${data.label} · ${data.code}` : data.label"
            >
              <AppIcon
                :name="
                  data.kind === 'member'
                    ? key === 'warehouseTypes'
                      ? 'stock'
                      : key === 'productTypes'
                        ? 'box'
                        : 'people'
                    : 'folder'
                "
                :size="17"
              />
              <span>{{ data.label }}</span>
            </span>
          </template>
        </el-tree>
      </section>
      <section class="panel mdm-panel">
        <div v-if="categoryPage" class="panel-heading">
          <div>
            <h2>{{ selectedCategory ? selectedCategory.name + ' · 下级分类' : page.title }}</h2>
            <small>{{ selectedCategory ? '上级目录：' + selectedCategory.name : '全部分类' }}</small>
          </div>
          <div class="heading-actions">
            <el-button
              v-if="selectedCategory && can('delete')"
              type="danger"
              plain
              :disabled="treeLoading || !!deleting"
              :loading="deleting === selectedCategory.id"
              @click="remove(selectedCategory)"
              >删除分类</el-button
            >
            <el-button
              v-if="can('create')"
              type="primary"
              :disabled="metadataLoading || treeLoading"
              @click="open()"
              ><AppIcon name="Plus" /> 新增{{ page.title }}</el-button
            >
          </div>
        </div>
        <div class="mdm-toolbar">
          <el-input
            v-model="filter.keyword"
            clearable
            placeholder="搜索编码、名称或关键字"
            style="width: 260px"
            @keyup.enter="search"
            ><template #prefix><AppIcon name="Search" /></template
          ></el-input>
          <el-select
            v-if="key !== 'numbering'"
            v-model="filter.status"
            placeholder="全部状态"
            clearable
            style="width: 140px"
            ><el-option
              v-for="item in dictionaries.mdm_status || []"
              :key="item.value"
              :label="item.label"
              :value="item.value"
          /></el-select>
          <el-select
            v-if="partner"
            v-model="filter.categoryId"
            clearable
            placeholder="全部分类"
            style="width: 150px"
            ><el-option
              v-for="item in references[categorySource] || []"
              :key="item.id"
              :label="item.name"
              :value="item.id"
          /></el-select>
          <el-button type="primary" @click="search">查询</el-button><el-button @click="reset">重置</el-button>
          <el-button class="refresh" @click="reload"><AppIcon name="Refresh" /> 刷新</el-button>
        </div>
        <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" />
        <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无资料" stripe>
          <el-table-column
            type="index"
            label="#"
            width="54"
            :index="(i: number) => (filter.pageNum - 1) * filter.pageSize + i + 1"
          />
          <el-table-column
            v-for="col in definition.columns"
            :key="col.key"
            :label="col.label"
            :min-width="col.width || 120"
            show-overflow-tooltip
          >
            <template #default="{ row }"
              ><el-image
                v-if="col.key === 'imageUrl' && row.imageUrl"
                class="mdm-product-thumbnail"
                :src="row.imageUrl"
                :preview-src-list="[row.imageUrl]"
                preview-teleported
                fit="contain"
              />
              <div v-else-if="col.key === 'imageUrl'" class="mdm-product-thumbnail thumbnail-placeholder">
                <AppIcon name="Picture" :size="22" /><small>暂无图片</small>
              </div>
              <span v-else :class="{ 'mdm-code': col.key === 'code' }">{{
                display(row, col)
              }}</span></template
            >
          </el-table-column>
          <el-table-column v-if="key !== 'numbering'" label="状态" width="110" fixed="right"
            ><template #default="{ row }"
              ><el-tag :type="active(row) ? 'success' : 'info'" effect="light" class="mdm-status">{{
                dictLabel('mdm_status', active(row) ? 'ENABLED' : 'DISABLED')
              }}</el-tag></template
            ></el-table-column
          >
          <el-table-column label="操作" :width="can('delete') ? 184 : 140" fixed="right"
            ><template #default="{ row }"
              ><el-button type="primary" link @click="open(row, true)">详情</el-button
              ><el-button v-if="can('edit')" type="primary" link @click="open(row)">编辑</el-button
              ><el-button
                v-if="can('delete') && key !== 'numbering'"
                type="danger"
                link
                :loading="deleting === row.id"
                @click="remove(row)"
                >删除</el-button
              ></template
            ></el-table-column
          >
        </el-table>
        <div class="mdm-pagination">
          <span>共 {{ total }} 条记录</span
          ><el-pagination
            v-model:current-page="filter.pageNum"
            v-model:page-size="filter.pageSize"
            :total="total"
            :page-sizes="[10, 20, 50, 100]"
            layout="sizes, prev, pager, next, jumper"
            @current-change="load()"
            @size-change="search"
          />
        </div>
      </section>
    </div>
    <el-dialog
      v-model="editing"
      :title="(readonly ? '查看' : id ? '编辑' : '新增') + page.title"
      :width="key === 'master' || partner ? '1040px' : '760px'"
      top="5vh"
      destroy-on-close
    >
      <el-form label-position="top" class="mdm-form">
        <section v-for="section in definition.sections" :key="section.title" class="mdm-section">
          <h3>{{ section.title }}</h3>
          <div class="mdm-fields">
            <el-form-item
              v-for="field in section.fields.filter(visibleField)"
              :key="field.key"
              :label="key === 'master' && field.kind === 'bool' ? undefined : field.label"
              :required="field.required"
              :class="{
                'mdm-wide': field.kind === 'textarea' || ['unitPlanId', 'location'].includes(field.key),
                'mdm-toggle': key === 'master' && field.kind === 'bool',
              }"
            >
              <el-select
                v-if="field.kind === 'dict'"
                :model-value="fieldValue(field)"
                :disabled="locked(field)"
                filterable
                @change="set(field, $event)"
                ><el-option
                  v-for="option in dictOptions(field)"
                  :key="option.value"
                  :value="option.value"
                  :label="option.label"
                  :disabled="!option.enabled"
              /></el-select>
              <el-tree-select
                v-else-if="field.kind === 'categoryParent'"
                :model-value="String(fieldValue(field) ?? '')"
                :data="parentOptions"
                node-key="id"
                :props="{ label: 'label', children: 'children', disabled: 'disabled' }"
                check-strictly
                clearable
                filterable
                :disabled="locked(field)"
                placeholder="一级分类（无上级目录）"
                @change="set(field, $event || '')"
              />
              <el-select
                v-else-if="field.kind === 'ref'"
                :model-value="String(fieldValue(field) ?? '')"
                :disabled="locked(field) || (field.key === 'unitPlanId' && !form.baseUnit)"
                :clearable="!field.required"
                filterable
                :placeholder="field.key === 'unitPlanId' && !form.baseUnit ? '请先选择基本单位' : '请选择'"
                :no-data-text="field.key === 'unitPlanId' ? '当前基本单位暂无多计量方案' : '无数据'"
                @change="set(field, $event)"
                ><el-option
                  v-for="option in refOptions(field)"
                  :key="option.id"
                  :label="
                    field.key === 'unitPlanId'
                      ? option.name +
                        ' · ' +
                        option.code +
                        '（换算基准：' +
                        (option.baseLabel || option.baseUnit) +
                        '）'
                      : option.name + ' · ' + option.code
                  "
                  :value="field.referenceValue === 'code' ? option.code : option.id"
                  :disabled="!option.enabled"
              /></el-select>
              <div v-else-if="key === 'master' && field.kind === 'bool'" class="toggle-line">
                <el-tooltip
                  :disabled="!trackingHints[field.key]"
                  :content="trackingHints[field.key]"
                  placement="top"
                >
                  <span>{{ field.label }}</span>
                </el-tooltip>
                <el-switch
                  :aria-label="field.label"
                  :model-value="Boolean(fieldValue(field))"
                  :disabled="locked(field)"
                  @update:model-value="set(field, $event)"
                />
              </div>
              <el-input-number
                v-else-if="field.kind === 'number'"
                :model-value="Number(fieldValue(field))"
                :min="field.min ?? 0"
                :max="field.max"
                :precision="field.precision ?? 0"
                :disabled="locked(field)"
                controls-position="right"
                @update:model-value="set(field, $event)"
              />
              <el-switch
                v-else-if="field.kind === 'bool'"
                :model-value="Boolean(fieldValue(field))"
                :disabled="locked(field)"
                @update:model-value="set(field, $event)"
              />
              <el-date-picker
                v-else-if="field.kind === 'date'"
                :model-value="String(fieldValue(field) ?? '')"
                type="date"
                value-format="YYYY-MM-DD"
                :disabled="locked(field)"
                @update:model-value="set(field, $event)"
              />
              <el-input
                v-else
                :model-value="String(fieldValue(field) ?? '')"
                :type="field.kind === 'textarea' ? 'textarea' : 'text'"
                :rows="3"
                :disabled="locked(field)"
                @update:model-value="set(field, $event)"
              />
            </el-form-item>
          </div>
        </section>
        <section v-if="key === 'measures'" class="mdm-section">
          <div class="mdm-section-head">
            <h3>换算关系</h3>
            <el-button
              v-if="!readonly"
              link
              type="primary"
              :disabled="!form.baseUnit"
              @click="units.push({ unitCode: '', unitLabel: '', factor: 0 })"
              >+ 新增换算关系</el-button
            >
          </div>
          <el-alert
            v-if="Number(form.usedCount) > 0"
            title="方案已被商品引用，原换算关系可保留并追加新单位。"
            type="info"
            :closable="false"
          />
          <div v-for="(line, index) in units" :key="index" class="mdm-unit">
            <span>1 {{ baseUnitLabel }} =</span>
            <el-input-number
              :model-value="unitQuantity(line)"
              :min="conversionAllowsDecimal(line) || unitLocked(index) ? 0.000001 : 1"
              :max="1000000"
              :step="conversionAllowsDecimal(line) ? 0.1 : 1"
              :precision="conversionAllowsDecimal(line) || unitLocked(index) ? undefined : 0"
              :disabled="unitLocked(index) || !conversionValue(line)"
              aria-label="换算数量"
              @update:model-value="line.unitsPerBase = $event ?? 0"
              @keydown="preventDecimalKey($event, line)"
              @paste="preventDecimalPaste($event, line)"
            />
            <el-select
              :model-value="conversionValue(line)"
              :disabled="unitLocked(index)"
              filterable
              placeholder="请选择换算单位"
              no-data-text="暂无可用的单计量单位"
              @change="selectConversionUnit(line, $event)"
            >
              <el-option
                v-for="option in conversionOptions"
                :key="option.code"
                :value="option.code"
                :label="
                  option.name + (option.allowDecimal === false || option.allowDecimal === 0 ? '（整数）' : '')
                "
              />
              <el-option
                v-if="
                  conversionValue(line) &&
                  !conversionOptions.some((option) => option.code === conversionValue(line))
                "
                :value="conversionValue(line)"
                :label="line.unitLabel || line.unitCode"
                disabled
              />
            </el-select>
            <el-button
              v-if="!readonly"
              type="danger"
              link
              :disabled="unitLocked(index)"
              @click="units.splice(index, 1)"
              >删除</el-button
            >
          </div>
        </section>
        <section v-if="key === 'master'" class="mdm-section">
          <h3>商品图片</h3>
          <div class="mdm-product-image">
            <el-image
              v-if="productImage"
              :src="productImage"
              :preview-src-list="[productImage]"
              preview-teleported
              fit="contain"
            />
            <div v-else class="image-placeholder">
              <AppIcon name="Picture" :size="28" /><small>暂无图片</small>
            </div>
            <div v-if="!readonly" class="image-actions">
              <el-button @click="imageInput?.click()"
                ><AppIcon name="Upload" /> {{ productImage ? '更换图片' : '选择图片' }}</el-button
              >
              <el-button v-if="productImage" link type="danger" @click="removeImage">移除图片</el-button>
              <small>JPG、PNG、WebP、GIF，最大 5 MB</small>
              <input
                ref="imageInput"
                type="file"
                accept="image/jpeg,image/png,image/webp,image/gif"
                hidden
                @change="chooseImage"
              />
            </div>
          </div>
        </section>
        <section v-if="key === 'master'" class="mdm-section">
          <h3>辅助属性</h3>
          <ProductAttributeEditor
            v-model="productAttributeTypeIds"
            :types="attributeTypes"
            :readonly="readonly"
          />
        </section>
        <div v-if="key === 'numbering'" class="mdm-preview">
          编码预览 <strong>{{ preview }}</strong>
        </div>
      </el-form>
      <template #footer
        ><el-button @click="editing = false">{{ readonly ? '关闭' : '取消' }}</el-button
        ><el-button v-if="!readonly" type="primary" :loading="saving" @click="save">保存</el-button></template
      >
    </el-dialog>
    <el-dialog v-model="importing" title="导入基础资料" width="540px">
      <p>
        下载 CSV 模板并填写字段。关联资料使用对应的编码或 ID，计量换算明细使用 JSON 数组；每次最多 500 条。
      </p>
      <el-button @click="template">下载模板</el-button
      ><el-button type="primary" @click="upload?.click()">选择 CSV 文件</el-button
      ><input ref="upload" type="file" accept=".csv,text/csv" hidden @change="importFile" />
      <template #footer><el-button @click="importing = false">关闭</el-button></template>
    </el-dialog>
  </div>
</template>
<style scoped>
.mdm-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px;
  flex-wrap: wrap;
}
.refresh {
  margin-left: auto;
}
.mdm-toolbar :deep(.el-button + .el-button) {
  margin-left: 0;
}
.mdm-panel {
  overflow: hidden;
}
.mdm-category-panel {
  min-width: 0;
  min-height: 360px;
}
.mdm-category-tree {
  margin: 0 10px;
  padding: 4px 0 8px;
  max-height: calc(100vh - 250px);
  min-height: 180px;
  overflow: auto;
  --el-tree-node-hover-bg-color: #eaf0ff;
}
.mdm-category-tree :deep(.el-tree-node__content) {
  height: 36px;
  border-radius: 7px;
}
.mdm-category-tree :deep(.el-tree-node.is-current > .el-tree-node__content) {
  background: #eaf0ff;
  color: var(--el-color-primary);
}
.mdm-tree-node {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  font-weight: 500;
}
.mdm-tree-node > span {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.mdm-tree-node .el-icon {
  flex-shrink: 0;
  color: var(--el-color-primary);
}
.mdm-tree-member {
  font-weight: 400;
}
.mdm-tree-member .el-icon,
.mdm-tree-node.inactive {
  color: #8796ab;
}
.mdm-code {
  color: var(--el-color-primary);
  font-weight: 600;
}
.mdm-status {
  white-space: nowrap;
}
.mdm-pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 18px;
  color: #65758e;
  font-size: 13px;
}
.mdm-form {
  max-height: 68vh;
  overflow: auto;
  padding: 0 8px 6px;
}
.mdm-section {
  border: 1px solid #e0e7f2;
  border-radius: 10px;
  padding: 16px;
  margin-bottom: 14px;
}
.mdm-section h3 {
  font-size: 15px;
  color: #21334e;
  margin: 0 0 16px;
}
.mdm-section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.mdm-section-head h3 {
  margin: 0;
}
.mdm-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}
.mdm-toggle {
  align-self: end;
}
.toggle-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
  padding: 0 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  white-space: nowrap;
}
.mdm-wide {
  grid-column: 1/-1;
}
.mdm-fields :deep(.el-form-item) {
  margin-bottom: 14px;
}
.mdm-fields :deep(.el-select),
.mdm-fields :deep(.el-input-number),
.mdm-fields :deep(.el-date-editor) {
  width: 100%;
}
.mdm-unit {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-top: 12px;
}
.mdm-unit .el-select {
  width: 180px;
}
.mdm-unit span {
  white-space: nowrap;
}
.mdm-product-thumbnail {
  width: 64px;
  height: 64px;
  border-radius: 7px;
  vertical-align: middle;
  background: #fff;
  border: 1px solid #e3e9f2;
  cursor: zoom-in;
}
.thumbnail-placeholder {
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 3px;
  color: #9ba9bc;
  background: #f7f9fc;
  cursor: default;
}
.thumbnail-placeholder small {
  font-size: 10px;
}
.mdm-product-image {
  display: flex;
  align-items: center;
  gap: 16px;
}
.mdm-product-image .el-image,
.image-placeholder {
  width: 125px;
  height: 125px;
  border: 1px solid #e0e7f2;
  border-radius: 8px;
}
.image-placeholder {
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 7px;
  color: #8796ab;
  background: #f7f9fc;
}
.image-actions {
  display: grid;
  justify-items: start;
  gap: 8px;
}
.image-actions small {
  color: #65758e;
}
.mdm-preview {
  display: flex;
  justify-content: space-between;
  background: #eef4ff;
  color: #2856b1;
  padding: 18px;
  border-radius: 8px;
}
@media (max-width: 720px) {
  .mdm-fields {
    grid-template-columns: 1fr;
  }
  .mdm-pagination {
    flex-wrap: wrap;
    gap: 10px;
  }
}
</style>
