import { request } from '@/utils/request'
import type {
  CopyEventRequest,
  CreateEventRequest,
  EditableEvent,
  Event,
  UpdateEventRequest,
} from '@/types/event'
import type { CheckInResponse, Order } from '@/types/order'

export function getOrganizerEvents(): Promise<Event[]> {
  return request({ url: '/organizer/events' })
}

export function createEvent(data: CreateEventRequest): Promise<Event> {
  return request({ url: '/organizer/events', method: 'POST', data })
}

/** 编辑回显直接读取主办方接口中的最新数据库信息。 */
export function getEditableEvent(id: number): Promise<EditableEvent> {
  return request({ url: `/organizer/events/${id}` })
}

/** 保存成功后后端删除详情缓存，此接口不主动读取或重建公共详情。 */
export function updateEvent(id: number, data: UpdateEventRequest): Promise<void> {
  return request({ url: `/organizer/events/${id}`, method: 'PUT', data })
}

/** 复制已结束活动，返回独立的新草稿；不会自动发布。 */
export function copyExpiredEvent(id: number, data: CopyEventRequest): Promise<Event> {
  return request({ url: `/organizer/events/${id}/copy`, method: 'POST', data })
}

export function publishEvent(id: number): Promise<void> {
  return request({ url: `/organizer/events/${id}/publish`, method: 'POST' })
}

export function getOrganizerOrders(): Promise<Order[]> {
  return request({ url: '/organizer/orders' })
}

export function checkInTicket(code: string): Promise<CheckInResponse> {
  return request({ url: '/organizer/check-in', method: 'POST', data: { code } })
}

/** 下架/恢复只切换可见性，沿用原活动、订单和发布记录。 */
export function setEventListed(id: number, listed: boolean): Promise<void> {
  return request({ url: `/organizer/events/${id}/${listed ? 'relist' : 'unlist'}`, method: 'POST' })
}
