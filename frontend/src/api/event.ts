import { request } from '@/utils/request'
import type { Event, EventQuery } from '@/types/event'

export function getEvents(params: EventQuery = {}): Promise<Event[]> {
  return request({ url: '/events', params })
}

export function getEvent(id: number): Promise<Event> {
  return request({ url: `/events/${id}` })
}
