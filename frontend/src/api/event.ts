import { request } from '@/utils/request'
import type { Event, EventQuery } from '@/types/event'

export function getEvents(params: EventQuery = {}): Promise<Event[]> {
  return request({ url: '/events', params })
}

/** 平台配置的精选活动，与后续按用户行为计算的热度榜不同。 */
export function getHotEvents(): Promise<Event[]> {
  return request({ url: '/events/hot' })
}

export function getEvent(id: number): Promise<Event> {
  return request({ url: `/events/${id}` })
}
