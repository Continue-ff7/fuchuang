import { request } from '@/utils/request'
import type { LoginRequest, LoginResponse, RegisterRequest, User } from '@/types/auth'
import type { SmsCodeResponse, SmsLoginRequest } from '@/types/auth'

export function login(data: LoginRequest): Promise<LoginResponse> {
  return request({ url: '/auth/login', method: 'POST', data })
}

export function register(data: RegisterRequest): Promise<LoginResponse> {
  return request({ url: '/auth/register', method: 'POST', data })
}

export function getCurrentUser(): Promise<User> {
  return request({ url: '/auth/me' })
}

export function logout(): Promise<void> {
  return request({ url: '/auth/logout', method: 'POST' })
}

export function sendLoginCode(phone: string): Promise<SmsCodeResponse> {
  return request({ url: '/auth/code', method: 'POST', data: { phone } })
}

export function loginBySms(data: SmsLoginRequest): Promise<LoginResponse> {
  return request({ url: '/auth/sms-login', method: 'POST', data })
}
