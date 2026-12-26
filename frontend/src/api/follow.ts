import { request } from '@/utils/request'
import type { User } from '@/types/auth'

export type FollowCard = Pick<User, 'id' | 'nickname' | 'avatar' | 'role'>
export interface FollowStatus {
  following: boolean
  fans: number
}

export function changeFollow(id: number, enabled: boolean) {
  return request<void>({ url: '/follows/' + id, method: enabled ? 'PUT' : 'DELETE' })
}

export function getFollowStatus(id: number) {
  return request<FollowStatus>({ url: '/social/' + id + '/status' })
}

export function getFans(id: number, before: number) {
  return request<FollowCard[]>({ url: '/social/' + id + '/fans', params: { before } })
}

export function getFollowing() {
  return request<FollowCard[]>({ url: '/follows' })
}

export function getCommon(id: number) {
  return request<FollowCard[]>({ url: '/follows/common/' + id })
}
