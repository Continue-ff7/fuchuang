import { request } from '@/utils/request'
import type { CreateEventRequest, Event } from '@/types/event'
import type { CheckInResponse, Order } from '@/types/order'

export function getOrganizerEvents(): Promise<Event[]> {
  return request({ url: '/organizer/events' })
}

export function createEvent(data: CreateEventRequest): Promise<Event> {
  return request({ url: '/organizer/events', method: 'POST', data })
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
