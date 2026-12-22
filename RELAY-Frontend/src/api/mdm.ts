import { request } from './http'
import type { PageResult } from './types'

export const mdmEndpoints = {
  master: 'products',
  productTypes: 'product-types',
  attributes: 'attributes',
  attributeValues: 'attribute-values',
  measures: 'unit-plans',
  singleUnits: 'single-units',
  stores: 'stores',
  warehouseTypes: 'warehouse-types',
  bankFiles: 'accounts',
  providers: 'providers',
  supplierTypes: 'supplierTypes',
  customers: 'customers',
  clientTypes: 'clientTypes',
  departments: 'departments',
  employees: 'employees',
  expenses: 'expenses',
  incomes: 'incomes',
  methods: 'methods',
  numbering: 'numbering',
} as const
export type MdmKey = keyof typeof mdmEndpoints
export type MdmCategoryKey = 'warehouseTypes' | 'supplierTypes' | 'clientTypes' | 'productTypes'
export function isMdmCategory(key: MdmKey): key is MdmCategoryKey {
  return (
    key === 'warehouseTypes' || key === 'supplierTypes' || key === 'clientTypes' || key === 'productTypes'
  )
}
export function isMdmKey(key: string): key is MdmKey {
  return Object.prototype.hasOwnProperty.call(mdmEndpoints, key)
}
export interface UnitLine {
  unitsPerBase?: number
  unitCode: string
  unitLabel?: string
  factor: number
}
export interface ProductAttribute {
  attributeId: string
  valueId: string
  attributeName?: string
  valueName?: string
}
export interface MdmRow {
  id: string
  code: string
  name: string
  enabled: boolean
  version: number
  units?: UnitLine[]
  attributes?: ProductAttribute[]
  attributeTypeIds?: string[]
  attributeTypes?: { id: string; name: string }[]
  imageUrl?: string
  [key: string]: unknown
}
export type MdmReferences = Record<string, MdmRow[]>
export interface MdmCategory {
  id: string
  code: string
  name: string
  enabled: boolean
  parentId?: string | null
}
export interface MdmCategoryMember extends Omit<MdmCategory, 'parentId'> {
  categoryId: string
}
export interface MdmCategoryTree {
  categories: MdmCategory[]
  members: MdmCategoryMember[]
}
export interface MdmQuery {
  keyword: string
  status: string
  categoryId: string
  parentId?: string
  pageNum: number
  pageSize: number
}
const url = (key: MdmKey) => '/mdm/' + mdmEndpoints[key]
export const mdmApi = {
  list: (key: MdmKey, params: MdmQuery) => request<PageResult<MdmRow>>({ url: url(key), params }),
  detail: (key: MdmKey, id: string) => request<MdmRow>({ url: url(key) + '/' + encodeURIComponent(id) }),
  remove: (key: MdmKey, id: string, version: number) =>
    request<void>({ url: url(key) + '/' + encodeURIComponent(id), method: 'delete', params: { version } }),
  save: (key: MdmKey, data: Record<string, unknown>, id?: string) =>
    request<void>({
      url: url(key) + (id ? '/' + encodeURIComponent(id) : ''),
      method: id ? 'put' : 'post',
      params: { minimal: true },
      data,
    }),
  saveProduct: (data: Record<string, unknown>, id?: string, image?: File) => {
    if (!image) return mdmApi.save('master', data, id)
    const body = new FormData()
    body.append('data', JSON.stringify(data))
    body.append('image', image)
    return request<void>({
      url: '/mdm/products' + (id ? '/' + encodeURIComponent(id) : '') + '/image-save',
      method: id ? 'put' : 'post',
      data: body,
      timeout: 60_000,
    })
  },
  export: (key: MdmKey, params: MdmQuery) => request<MdmRow[]>({ url: url(key) + '/export', params }),
  import: (key: MdmKey, data: Record<string, unknown>[]) =>
    request<number>({ url: url(key) + '/import', method: 'post', data }),
  references: (context: string) => request<MdmReferences>({ url: '/mdm/references', params: { context } }),
  categoryTree: (key: MdmCategoryKey) => request<MdmCategoryTree>({ url: url(key) + '/category-tree' }),
}
