export interface TicketType {
  id: number
  name: string
  price_cents: number
  available_stock: number
  early_bird: boolean
  sale_mode: 'NORMAL' | 'SECKILL'
  sale_starts_at?: string | null
  sale_ends_at?: string | null
  per_user_limit: number
}

export interface Event {
  poster?: string
  organizer_id: number
  organizer_avatar?: string
  hot?: boolean
  id: number
  title: string
  category: string
  city: string
  venue: string
  address: string
  description: string
  starts_at: string
  ends_at: string
  sale_starts_at: string
  sale_ends_at: string
  status: string
  theme: string
  organizer_name: string
  min_price_cents: number
  available_stock: number
  tickets: TicketType[]
  paid_orders?: number
}

export interface EventQuery {
  category?: string
  keyword?: string
  page?: number
}

export interface EventScheduleRequest {
  startsAt: string
  endsAt: string
  saleStartsAt: string
  saleEndsAt: string
}

/** 时间可整组省略，表示保持原值；不提交票价、库存或主办方 ID。 */
export interface UpdateEventRequest extends Partial<EventScheduleRequest> {
  posterId?: string
  earlyStartsAt?: string
  earlyEndsAt?: string
  title: string
  venue: string
  address: string
  description: string
}

export type EditableEvent = Pick<
  Event,
  | 'poster'
  | 'tickets'
  | 'id'
  | 'status'
  | 'title'
  | 'venue'
  | 'address'
  | 'description'
  | 'starts_at'
  | 'ends_at'
  | 'sale_starts_at'
  | 'sale_ends_at'
> & {
  schedule_editable: boolean
  schedule_edit_reason: string
}

export interface CopyEventRequest extends EventScheduleRequest {
  title: string
}

export interface CreateEventRequest {
  posterId?: string
  title: string
  category: string
  city: string
  venue: string
  address: string
  description: string
  startsAt: string
  endsAt: string
  saleStartsAt: string
  saleEndsAt: string
  tickets: {
    saleMode?: 'NORMAL' | 'SECKILL'
    saleStartsAt?: string
    saleEndsAt?: string
    name: string
    priceCents: number
    stock: number
    perUserLimit: number
  }[]
}
