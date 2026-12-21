export function money(value: unknown) {
  return typeof value === 'number' || (typeof value === 'string' && value !== '')
    ? new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY', maximumFractionDigits: 2 }).format(
        Number(value),
      )
    : '—'
}
export function number(value: unknown) {
  return typeof value === 'number' ? value.toLocaleString('zh-CN') : String(value ?? '—')
}
