export interface Ticket {
  id: string
  code: string
  status: string
  checked_at: string | null
}

export interface Order {
  id: string
  event_title: string
  sale_mode: 'NORMAL' | 'SECKILL'
  ticket_name: string
  venue: string
  starts_at: string
  quantity: number
  amount_cents: number
  status: string
  expires_at: string
  created_at: string
  tickets?: Ticket[]
  buyer_name?: string
  message?: string
}

export interface CreateOrderRequest {
  ticketTypeId: number
  quantity: number
  requestKey: string
}

export interface CheckInResponse {
  message: string
  alreadyUsed: boolean
  eventTitle: string
  ticketName: string
}
