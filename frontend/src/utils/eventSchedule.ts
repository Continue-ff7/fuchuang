import type { EventScheduleRequest } from '@/types/event'

/** 输入框明确使用北京时间，避免浏览器处于其他时区时把时间整体挪动。 */
export function shanghaiDateTimeInput(value: string | Date): string {
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hourCycle: 'h23',
  })
    .format(new Date(value))
    .replace(' ', 'T')
}

/** 为新草稿建议七天后的时间，必须由用户确认后才提交。 */
export function defaultEventSchedule(): EventScheduleRequest {
  const wall = new Date(Date.now() + 8 * 3600000)
  wall.setUTCDate(wall.getUTCDate() + 7)
  wall.setUTCHours(19, 0, 0, 0)
  const startsAt = wall.toISOString().slice(0, 19)
  wall.setUTCHours(21)
  const endsAt = wall.toISOString().slice(0, 19)
  wall.setUTCHours(18)
  return {
    startsAt,
    endsAt,
    saleStartsAt: shanghaiDateTimeInput(new Date()),
    saleEndsAt: wall.toISOString().slice(0, 19),
  }
}

/** 前端辅助提示，最终以后台服务器时间和校验结果为准。 */
export function scheduleError(form: EventScheduleRequest): string {
  const values = [form.startsAt, form.endsAt, form.saleStartsAt, form.saleEndsAt].map((value) =>
    Date.parse(value + '+08:00'),
  )
  if (values.some((value) => !Number.isFinite(value))) return '请完整填写四项时间（北京时间）'
  const [start, end, saleStart, saleEnd] = values as [number, number, number, number]
  if (start <= Date.now()) return '活动开始时间必须晚于当前时间'
  if (end <= start) return '活动结束时间必须晚于开始时间'
  if (saleEnd <= saleStart) return '停售时间必须晚于开售时间'
  if (saleEnd > start) return '停售时间不能晚于活动开始时间'
  return ''
}
