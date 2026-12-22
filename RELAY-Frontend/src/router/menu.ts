import type { Column, MenuGroup, PageDefinition, PageKind, Scope } from '@/api/types'

const docColumns: Column[] = [
  { key: 'code', label: '单据编号', width: 162 },
  { key: 'date', label: '业务日期', width: 118 },
  { key: 'partner', label: '往来单位 / 仓库', width: 160 },
  { key: 'name', label: '商品及规格', width: 190 },
  { key: 'quantity', label: '数量', format: 'number', width: 88 },
  { key: 'amount', label: '含税金额', format: 'money', width: 140 },
  { key: 'applicant', label: '经办人', width: 98 },
  { key: 'status', label: '状态', format: 'status', width: 110 },
]
const masterColumns: Column[] = [
  { key: 'code', label: '编码', width: 140 },
  { key: 'name', label: '名称', width: 200 },
  { key: 'detail', label: '规格 / 说明', width: 220 },
  { key: 'category', label: '分类', width: 140 },
  { key: 'updatedAt', label: '更新时间', width: 168 },
  { key: 'status', label: '状态', format: 'status', width: 100 },
]
export const stockColumns: Column[] = [
  { key: 'code', label: 'SKU 编码', width: 135 },
  { key: 'name', label: '商品 / 规格', width: 190 },
  { key: 'warehouse', label: '仓库', width: 125 },
  { key: 'onHand', label: '现存量', format: 'number', width: 90 },
  { key: 'reserved', label: '预留量', format: 'number', width: 90 },
  { key: 'frozen', label: '冻结量', format: 'number', width: 90 },
  { key: 'available', label: '可用量', format: 'number', width: 90 },
  { key: 'incoming', label: '在途量', format: 'number', width: 90 },
  { key: 'atp', label: '7 日 ATP', format: 'number', width: 100 },
  { key: 'status', label: '状态', format: 'status', width: 108 },
]

function group(label: string, icon: string, kind: PageKind, items: string[][], domain = ''): MenuGroup {
  return {
    label,
    icon,
    pages: items.map(([key, title, prefix, endpoint, pageKind]) => {
      const type = (pageKind || kind) as PageKind
      return {
        key,
        title,
        group: label,
        icon,
        kind: type,
        prefix,
        endpoint: endpoint || (domain ? `/${domain}/${key}` : undefined),
        columns:
          type === 'document' || type === 'drafts'
            ? type === 'document'
              ? [
                  ...(key === 'todo' ? [{ key: 'documentType', label: '单据类型', width: 130 }] : []),
                  ...docColumns,
                  { key: 'approvalStatus', label: '审批状态', width: 170 },
                ]
              : docColumns
            : type === 'stock'
              ? stockColumns
              : masterColumns,
      }
    }),
  }
}

export const enterpriseMenus: MenuGroup[] = [
  group('概览', 'House', 'dashboard', [
    ['home', '工作台'],
    ['todo', '审批与待办', '', '/workflow/tasks', 'document'],
    ['drafts', '草稿箱', '', '/drafts', 'drafts'],
  ]),
  group(
    '采购管理',
    'ShoppingCart',
    'document',
    [
      ['pr', '请购单', 'PR', '/purchase/requisitions'],
      ['rfq', '询价单', 'RFQ', '/purchase/rfqs'],
      ['offers', '供应商报价单', 'QT'],
      ['bid', '比价单', 'CMP'],
      ['porder', '采购订单', 'PO', '/purchase/orders'],
      ['pret', '采购退货单', 'PRT'],
      ['loss', '采购报损单', 'PL'],
      ['pinv', '采购发票登记', 'PI'],
      ['supplierStmt', '供应商对账单', 'PS'],
      ['buy', '请购与采购', '', '', 'report'],
    ],
    'purchase',
  ),
  group(
    '销售管理',
    'TrendCharts',
    'document',
    [
      ['quote', '销售报价单', 'SQ'],
      ['sorder', '销售订单', 'SO', '/sales/orders'],
      ['noticeShip', '发货通知单', 'DN'],
      ['sret', '销售退货单', 'SRT'],
      ['sinv', '销售开票单', 'SI'],
      ['clientStmt', '客户对账单', 'CS'],
      ['sale', '报价与销售', '', '', 'report'],
    ],
    'sales',
  ),
  group(
    '仓库管理',
    'Box',
    'document',
    [
      ['stock', '库存与 ATP', '', '/wms/stocks', 'stock'],
      ['receipt', '采购收货单', 'GR'],
      ['quality', '质检单', 'QC'],
      ['inbound', '采购入库单', 'IN'],
      ['outbound', '销售出库单', 'OUT'],
      ['returnIn', '退货入库单', 'RIN'],
      ['returnOut', '退货出库单', 'ROUT'],
      ['relocate', '仓库调拨单', 'TR'],
      ['revalue', '成本调整单', 'CV'],
      ['assembly', '组装单', 'ASM'],
      ['dismantle', '拆卸单', 'DS'],
      ['damage', '库存报损单', 'DM'],
      ['check', '盘点单', 'PD'],
      ['moves', '库存台账', '', '', 'report'],
      ['plan', '补货建议', '', '', 'stock'],
      ['shipping', '收货与出库', '', '', 'report'],
    ],
    'wms',
  ),
  group(
    '财务管理',
    'Wallet',
    'document',
    [
      ['ar', '应收单', 'AR'],
      ['ap', '应付单', 'AP'],
      ['payReq', '付款申请单', 'PA'],
      ['receipts', '收款单', 'RC'],
      ['payments', '付款单', 'PM'],
      ['writeoffs', '收付款核销', 'WO', '/finance/writeoffs'],
      ['convert', '应付转应收', 'AD'],
      ['convertBack', '应收转应付', 'AD'],
      ['offset', '应收应付对冲', 'OFF'],
      ['refunds', '退款单', 'REF'],
      ['bills', '发票与核销', '', '', 'report'],
      ['ledger', '凭证与总账', '', '', 'report'],
      ['end', '勾稽与关账', '', '', 'readonly'],
      ['opening', '账套初始化', '', '', 'master'],
    ],
    'finance',
  ),
  group(
    '报表中心',
    'DataAnalysis',
    'report',
    [
      ['pReport', '采购执行报表'],
      ['sReport', '销售业绩报表'],
      ['wReport', '库存收发存报表'],
      ['aging', '往来账龄报表'],
      ['margin', '销售毛利报表'],
      ['cashflow', '资金收支报表'],
    ],
    'reports',
  ),
  group(
    '运营与配置',
    'Operation',
    'master',
    [
      ['media', '营销视频', '', '', 'readonly'],
      ['flow', '工作流设计', '', '', 'workflow'],
      ['knowledge', '知识库'],
      ['aiUsage', 'AI 用量', '', '', 'report'],
    ],
    'workflow',
  ),
  group(
    '租户管理',
    'Setting',
    'master',
    [
      ['access', '角色与权限', '', '/roles'],
      ['users', '账号管理', '', '/users'],
      ['settings', '租户与 AI'],
      ['companyMail', '公司邮箱', '', '/tenant/mailbox'],
      ['logs', '审计日志', '', '', 'readonly'],
    ],
    'tenant',
  ),
  group(
    '基础资料',
    'Collection',
    'master',
    [
      ['master', '商品档案', '', '/mdm/products'],
      ['productTypes', '商品分类', '', '/mdm/product-types'],
      ['attributes', '辅助属性', '', '/mdm/attributes'],
      ['measures', '多计量单位', '', '/mdm/unit-plans'],
      ['singleUnits', '单计量单位', '', '/mdm/single-units'],
      ['stores', '仓库'],
      ['warehouseTypes', '仓库分类', '', '/mdm/warehouse-types'],
      ['bankFiles', '公司账户', '', '/mdm/accounts'],
      ['providers', '供应商'],
      ['supplierTypes', '供应商分类'],
      ['customers', '客户'],
      ['clientTypes', '客户分类'],
      ['departments', '部门'],
      ['employees', '职员'],
      ['expenses', '支出类别'],
      ['incomes', '收入类别'],
      ['methods', '结算方式'],
      ['numbering', '单据编码规则'],
    ],
    'mdm',
  ),
]
export const platformMenus: MenuGroup[] = [
  group(
    '系统管理',
    'Grid',
    'master',
    [
      ['overview', '平台总览', '', '', 'dashboard'],
      ['tenants', '公司租户'],
      ['menus', '菜单管理', '', '/platform/resources'],
      ['models', 'AI 模型配置'],
      ['dictionary', '数据字典'],
      ['monitor', '运行监控', '', '', 'readonly'],
      ['trail', '平台审计', '', '', 'readonly'],
      ['tenantDrafts', '草稿箱', '', '', 'drafts'],
    ],
    'platform',
  ),
]
export const allPages = [...enterpriseMenus, ...platformMenus].flatMap((item) => item.pages)
export const pageByKey = Object.fromEntries(allPages.map((page) => [page.key, page])) as Record<
  string,
  PageDefinition
>
export function menuFor(scope: Scope) {
  return scope === 'platform' ? platformMenus : enterpriseMenus
}
export function pagePath(key: string) {
  return '/' + key
}
