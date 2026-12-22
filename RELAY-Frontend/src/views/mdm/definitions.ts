import type { MdmKey } from '@/api/mdm'

export interface Field {
  key: string
  label: string
  kind?: 'text' | 'number' | 'dict' | 'ref' | 'date' | 'bool' | 'textarea' | 'categoryParent'
  source?: string
  referenceValue?: 'code'
  required?: boolean
  initial?: string | number | boolean
  min?: number
  max?: number
  precision?: number
}
export interface Definition {
  sections: { title: string; fields: Field[] }[]
  columns: { key: string; label: string; width?: number; dict?: string; reference?: string }[]
}
const f = (key: string, label: string, required = false): Field => ({ key, label, required })
const d = (key: string, label: string, source: string, initial?: string): Field => ({
  key,
  label,
  kind: 'dict',
  source,
  required: true,
  initial,
})
const r = (key: string, label: string, source: string, required = true): Field => ({
  key,
  label,
  kind: 'ref',
  source,
  required,
})
const n = (key: string, label: string, initial = 0, precision = 0, min = 0, max?: number): Field => ({
  key,
  label,
  kind: 'number',
  initial,
  precision,
  min,
  max,
  required: true,
})
const b = (key: string, label: string, initial = false): Field => ({ key, label, kind: 'bool', initial })
const base = [f('code', '编码', true), f('name', '名称', true)]
const remark: Field = { key: 'remark', label: '备注', kind: 'textarea' }
const status: Field = {
  key: 'enabled',
  label: '状态',
  kind: 'dict',
  source: 'mdm_status',
  initial: true,
  required: true,
}
const c = (key: string, label: string, width?: number, dict?: string) => ({ key, label, width, dict })
const section = (title: string, fields: Field[]) => ({ title, fields })
const simple = (extra: Field[] = [], columns: Definition['columns'] = []): Definition => ({
  sections: [section('基本信息', [...base, ...extra, status, remark])],
  columns: [c('code', '编码', 140), c('name', '名称', 180), ...columns, c('remark', '备注', 180)],
})
const category = (memberLabel: string): Definition =>
  simple(
    [{ key: 'parentId', label: '上级目录', kind: 'categoryParent' }],
    [c('parentName', '上级目录', 150), c('linkedCount', `关联${memberLabel}数`, 130)],
  )
const partner = (customer: boolean): Definition => ({
  sections: [
    section('基本信息', [
      ...base,
      r('categoryId', '分类', customer ? 'clientTypes' : 'supplierTypes'),
      f('uscc', '统一社会信用代码'),
      status,
    ]),
    section('联系人及地址', [
      f('contact', '联系人', true),
      f('tel', '联系电话', true),
      f('email', '电子邮箱'),
      f('region', '地区'),
      f('address', '详细地址'),
      f('owner', '负责人'),
    ]),
    section('结算信息', [
      { key: 'sinceDate', label: '合作日期', kind: 'date', required: true },
      r('methodId', '结算方式', 'methods'),
      ...(customer ? [n('creditLimit', '信用额度', 0, 2)] : []),
      f('bank', '开户银行'),
      f('bankNo', '银行账号'),
      remark,
    ]),
  ],
  columns: [
    c('code', '编码', 140),
    c('name', '名称', 220),
    c('categoryName', '分类', 130),
    c('contact', '联系人', 110),
    c('tel', '联系电话', 145),
    c('methodName', '结算方式', 135),
    ...(customer ? [c('creditLimit', '信用额度', 120)] : []),
  ],
})
export const definitions: Record<MdmKey, Definition> = {
  master: {
    sections: [
      section('商品基本信息', [
        f('code', 'SKU 编码', true),
        f('name', '商品名称', true),
        r('categoryId', '商品分类', 'product-types'),
        d('taxRate', '默认税率', 'mdm_tax_rate', '13'),
        f('barcode', '条形码'),
        status,
      ]),
      section('计量与价格', [
        { ...r('baseUnit', '基本单位', 'single-units'), referenceValue: 'code' },
        b('multiUnit', '开启多计量单位'),
        r('unitPlanId', '多计量单位', 'unit-plans'),
        n('cost', '参考采购价（基本单位）', 0, 2),
        n('price', '参考销售价（基本单位）', 0, 2),
      ]),
      section('库存与采购', [
        r('warehouseId', '默认仓库', 'stores'),
        r('supplierId', '首选供应商', 'providers', false),
        n('safetyStock', '安全库存', 0, 4),
        n('maxStock', '最高库存', 0, 4),
        n('leadDays', '采购提前期（天）'),
        n('minPurchase', '最小采购量', 1, 4),
        f('location', '库位'),
        n('shelfLife', '保质期（天）'),
        f('origin', '产地'),
        b('lotManaged', '批次管理'),
        b('serialManaged', '序列号管理'),
        remark,
      ]),
    ],
    columns: [
      c('imageUrl', '商品图片', 110),
      c('code', 'SKU 编码', 155),
      c('name', '商品名称', 180),
      c('category', '分类', 120),
      c('attributeTypes', '辅助属性', 220),
      c('unitPlanName', '计量单位 / 方案', 145),
      c('warehouseName', '默认仓库', 130),
      c('price', '参考售价', 105),
      c('safetyStock', '安全库存', 100),
    ],
  },
  productTypes: category('商品'),
  attributes: simple(),
  attributeValues: simple(),
  measures: {
    sections: [
      section('方案信息', [
        f('code', '编码', true),
        f('name', '方案名称', true),
        { ...r('baseUnit', '换算基准单位', 'single-units'), referenceValue: 'code' },
        status,
        remark,
      ]),
    ],
    columns: [
      c('code', '编码', 140),
      c('name', '方案名称', 180),
      c('baseLabel', '换算基准单位', 130),
      c('units', '换算关系', 300),
      c('usedCount', '引用商品数', 115),
      c('remark', '备注', 160),
    ],
  },
  singleUnits: simple([b('allowDecimal', '允许小数')], [c('allowDecimal', '允许小数', 120)]),
  stores: simple(
    [
      { ...r('kind', '仓库类型', 'warehouse-types'), referenceValue: 'code' },
      f('manager', '负责人', true),
      f('tel', '联系电话'),
      f('address', '仓库地址'),
    ],
    [
      c('kindName', '仓库类型', 150),
      c('manager', '负责人', 110),
      c('tel', '联系电话', 145),
      c('address', '仓库地址', 220),
      c('linkedCount', '关联商品数', 110),
    ],
  ),
  warehouseTypes: category('仓库'),
  bankFiles: simple(
    [
      f('holder', '账户户名', true),
      f('bank', '开户银行', true),
      f('accountNo', '银行账号', true),
      b('defaultFlag', '默认收付账户'),
    ],
    [
      c('holder', '账户户名', 180),
      c('bank', '开户银行', 190),
      c('accountNo', '银行账号', 170),
      c('defaultFlag', '默认收付', 110),
    ],
  ),
  providers: partner(false),
  customers: partner(true),
  supplierTypes: category('供应商'),
  clientTypes: category('客户'),
  departments: simple(
    [r('parentId', '上级部门', 'departments', false), f('owner', '部门负责人')],
    [c('parentName', '上级部门', 160), c('owner', '负责人', 140), c('linkedCount', '在职人数', 110)],
  ),
  employees: simple(
    [r('departmentId', '所属部门', 'departments'), f('job', '岗位'), f('phone', '联系电话')],
    [c('departmentName', '所属部门', 180), c('job', '岗位', 140), c('phone', '联系电话', 145)],
  ),
  expenses: simple(),
  incomes: simple(),
  methods: simple(),
  numbering: {
    sections: [
      section('编码规则', [
        { ...f('name', '单据类型', true) },
        f('prefix', '编码前缀', true),
        d('period', '日期段', 'mdm_number_period', 'MONTH'),
        n('width', '流水号位数', 4, 0, 2, 9),
        n('nextNumber', '下一流水号', 1, 0, 1, 999999999),
      ]),
    ],
    columns: [
      c('name', '单据类型', 200),
      c('prefix', '编码前缀', 130),
      c('period', '日期段', 180, 'mdm_number_period'),
      c('width', '流水位数', 125),
      c('nextNumber', '下一流水号', 135),
      c('example', '编码示例', 200),
      c('customized', '配置来源', 125),
    ],
  },
}
