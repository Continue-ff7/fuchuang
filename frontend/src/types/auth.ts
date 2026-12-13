export interface User {
  id: number
  phone: string
  nickname: string
  role: 'USER' | 'ORGANIZER'
  avatar?: string | null
}

export interface LoginRequest {
  phone: string
  password: string
}

export interface RegisterRequest extends LoginRequest {
  nickname: string
}

export interface LoginResponse {
  token: string
  user: User
}

export interface SmsLoginRequest {
  phone: string
  code: string
}

export interface SmsCodeResponse {
  retryAfterSeconds: number
  expiresInSeconds: number
  message: string
}
