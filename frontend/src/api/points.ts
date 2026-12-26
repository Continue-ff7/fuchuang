import { request } from '@/utils/request'

export interface Points {
  today: string
  balance: number
  streak: number
  days: number[]
  records: { date: string; points: number; bonus: number }[]
  more: boolean
}

export function getPoints(before?: string) {
  return request<Points>({ url: '/points', params: { before } })
}

export function signToday() {
  return request<number>({ url: '/points/sign', method: 'POST' })
}
