import { request } from '@/utils/request'
import type { CreateOrderRequest } from '@/types/order'

export interface EarlyResult {
  id: string
  state: 'PENDING' | 'DONE' | 'FAILED' | 'CLOSED'
  orderId?: string
  reason?: string
}

export function submitEarly(data: CreateOrderRequest): Promise<EarlyResult> {
  return request({ url: '/orders/early', method: 'POST', data })
}

export function getEarlyResult(id: string): Promise<EarlyResult> {
  return request({ url: '/orders/early/' + encodeURIComponent(id) })
}

export function currentEarly(ticket: number): Promise<EarlyResult | undefined> {
  return request({ url: '/orders/early/ticket/' + ticket })
}
