// RELAY V1.7.2 原型中的 24 × 24 线框图标
export const relayIcons: Record<string, { label: string; path: string }> = {
  folder: {
    label: '目录',
    path: 'M3 6q0-2 2-2h5l3 3h7q1 0 1 2v9q0 2-2 2H5q-2 0-2-2ZM3 11h18M7 15h5',
  },
  layers: {
    label: '模块',
    path: 'M2 7l10-5 10 5-10 5ZM2 12l10 5 10-5M2 17l10 5 10-5',
  },
  contract: {
    label: '单据',
    path: 'M5 3h10l4 4v14H5zM14 3v5h5M9 12h6m-6 4h4',
  },
  qc: {
    label: '任务',
    path: 'M8 4H5a1 1 0 0 0-1 1v16h16V4h-4M9 2h6v4H9zM8 13l3 3 5-6',
  },
  book: {
    label: '台账',
    path: 'M12 6Q8 3 2 5v14q6-2 10 1 4-3 10-1V5Q16 3 12 6v14M6 9h2m8 0h2',
  },
  stock: {
    label: '仓库',
    path: 'M3 21V8l9-5 9 5v13H3zM7 21V11h10v10M8 14h8m-8 3h8',
  },
  ship: {
    label: '物流',
    path: 'M2 17V5h12v12H8m6-9h4l4 5v4h-2M4 17a2 2 0 1 0 4 0 2 2 0 0 0-4 0m12 0a2 2 0 1 0 4 0 2 2 0 0 0-4 0M14 17h2',
  },
  box: {
    label: '物料',
    path: 'M3 7l9-5 9 5v10l-9 5-9-5z M3 7l9 5 9-5M12 12v10M7.5 4.5l9 5',
  },
  people: {
    label: '人员',
    path: 'M15 21v-2a5 5 0 0 0-5-5H7a5 5 0 0 0-5 5v2M12 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0M16 4a4 4 0 0 1 0 7m2 4q4 1 4 6',
  },
  buy: {
    label: '采购',
    path: 'M2 3h3l3 13h11l3-10H6M9 20a1 1 0 1 1-2 0 1 1 0 0 1 2 0m11 0a1 1 0 1 1-2 0 1 1 0 0 1 2 0',
  },
  plan: {
    label: '统计',
    path: 'M3 18V9m6 9V5m6 13v-7m6 7V3M2 21h20',
  },
  alert: {
    label: '异常',
    path: 'M12 8v5m0 3v.2M2 20h20L12 3z',
  },
  shield: {
    label: '权限',
    path: 'M12 2Q8 5 4 5v6q0 7 8 11 8-4 8-11V5q-4 0-8-3ZM9 12l2 2 4-5',
  },
  star: {
    label: '收藏',
    path: 'M10 4q1 9 9 9-8 1-9 9-1-8-9-9 8 0 9-9ZM19 2v6m-3-3h6',
  },
  plus: {
    label: '新增',
    path: 'M5 12h14M12 5v14',
  },
  pen: {
    label: '编辑',
    path: 'M4 16 16 4q2-2 4 0t0 4L8 20l-5 1ZM14 6l4 4M13 21h8',
  },
  check: {
    label: '完成',
    path: 'M4 12l5 5L20 6',
  },
  down: {
    label: '导出',
    path: 'M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5',
  },
  remove: {
    label: '删除',
    path: 'M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15m-7 4v7m4-7v7',
  },
  arrow: {
    label: '跳转',
    path: 'M4 12h16m-6-6 6 6-6 6',
  },
  route: {
    label: '流程',
    path: 'M3 3h7v6H3zM14 15h7v6h-7zM6 9v9h8M14 6h4v5',
  },
  money: {
    label: '资金',
    path: 'M20 8V5H5a2 2 0 1 0 0 4h16v11H5a2 2 0 0 1-2-2V7m18 6h-5v3h5',
  },
  home: {
    label: '工作台',
    path: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  },
  filter: {
    label: '配置',
    path: 'M3 6h10m4 0h4M3 18h4m4 0h10M3 12h4m4 0h10M14 4v4M8 10v4m0 2v4',
  },
  building: {
    label: '企业',
    path: 'M4 21V3h11v18M15 8h5v13H2m6-14h3m-3 4h3m-3 4h3',
  },
  sales: {
    label: '销售',
    path: 'M5 4h14v18l-3-2-4 2-4-2-3 2z M9 2v4m6-4v4M9 10h6m-6 4h4',
  },
  time: {
    label: '时间',
    path: 'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 6v6l4 2',
  },
  play: {
    label: '视频',
    path: 'M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0M10 8l6 4-6 4z',
  },
  move: {
    label: '流转',
    path: 'M3 7h17l-4-4M21 17H4l4 4',
  },
  brain: {
    label: '智能',
    path: 'M9 16H6l-3-5 3-6h5l4 6-3 5ZM8 13l4-6h6l3 6-3 6h-6z',
  },
  pulse: {
    label: '监控',
    path: 'M2 12h5l3-9 4 18 3-9h5',
  },
  card: {
    label: '账户',
    path: 'M2 5h20v14H2ZM2 10h20M6 15h4',
  },
  search: {
    label: '搜索',
    path: 'M18 10.5a7.5 7.5 0 1 0-15 0 7.5 7.5 0 0 0 15 0M16 16l5 5',
  },
  back: {
    label: '返回',
    path: 'M21 12H3l7-7m-7 7 7 7',
  },
  mail17: {
    label: '邮箱',
    path: 'M3 5h18v14H3z M3 6l9 7 9-7',
  },
  user: {
    label: '账号',
    path: 'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21v-1a8 6 0 0 1 16 0v1Z',
  },
  lock: {
    label: '安全',
    path: 'M5 10h14v11H5ZM8 10V7a4 4 0 0 1 8 0v3m-4 4v3',
  },
  save: {
    label: '保存',
    path: 'M3 4h14l4 4v13H3ZM8 4v6h8V4M8 21v-7h8v7',
  },
  pin: {
    label: '位置',
    path: 'M20 10Q20 15 12 22 4 15 4 10a8 8 0 1 1 16 0M15 10a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  },
  reset: {
    label: '刷新',
    path: 'M3 11a9 9 0 1 1 2 7M3 4v7h7',
  },
}
