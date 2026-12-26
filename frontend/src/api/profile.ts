import { request } from '@/utils/request'
import type { User, LoginResponse, RegisterRequest } from '@/types/auth'
import type { Event } from '@/types/event'

export interface Profile extends Omit<User, 'phone'> {
  city: string
  bio: string
  cover?: string
  events: Pick<Event, 'id' | 'title' | 'poster' | 'category' | 'starts_at' | 'theme' | 'venue'>[]
}
export function joinOrganizer(account: RegisterRequest, code: string, city: string, bio: string) {
  return request<LoginResponse>({
    url: '/auth/organizer',
    method: 'POST',
    data: { account, code, city, bio },
  })
}
export function getProfile(id: number) {
  return request<Profile>({ url: '/profiles/' + id })
}
export function saveProfile(data: {
  nickname: string
  city: string
  bio: string
  avatarId?: string
  coverId?: string
}) {
  return request<User>({ url: '/profiles/me', method: 'PUT', data })
}
export function uploadImage(file: File, kind: string) {
  const data = new FormData()
  data.append('file', file)
  data.append('kind', kind)
  return request<string>({
    url: '/files',
    method: 'POST',
    data,
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 30000,
  })
}
