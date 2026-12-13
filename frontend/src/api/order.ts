import { request } from '@/utils/request'
import type { CreateOrderRequest, Order } from '@/types/order'

export function createOrder(data: CreateOrderRequest): Promise<Order> {
  return request({ url: '/orders', method: 'POST', data })
}

export function getOrders(): Promise<Order[]> {
  return request({ url: '/orders' })
}

export function getOrder(id: string): Promise<Order> {
  return request({ url: `/orders/${id}` })
}

export function payOrder(id: string): Promise<Order> {
  return request({ url: `/orders/${id}/pay`, method: 'POST' })
}

export function cancelOrder(id: string): Promise<void> {
  return request({ url: `/orders/${id}/cancel`, method: 'POST' })
}
