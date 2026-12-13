export interface TicketType {
  id: number
  name: string
  price_cents: number
  available_stock: number
  per_user_limit: number
}

export interface Event {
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

export interface CreateEventRequest {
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
    name: string
    priceCents: number
    stock: number
    perUserLimit: number
  }[]
}
