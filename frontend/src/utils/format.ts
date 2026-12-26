export function money(cents: number): string {
  return (cents / 100).toFixed(cents % 100 ? 2 : 0)
}

export function date(value: string): string {
  if (!value) return ''
  return new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(new Date(value))
}

export const statusName: Record<string, string> = {
  PENDING: '待支付',
  PAID: '已支付',
  CLOSED: '已关闭',
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  OFFLINE: '已下架',
  USED: '已核销',
  VALID: '待核销',
}
