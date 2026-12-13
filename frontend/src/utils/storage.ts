import type { LoginResponse, User } from '@/types/auth'

const SESSION_KEY = 'fuchang.session'

export function readSession(): LoginResponse | null {
  try {
    const value: unknown = JSON.parse(sessionStorage.getItem(SESSION_KEY) || 'null')
    if (!value || typeof value !== 'object') return null
    const session = value as Partial<LoginResponse>
    const user = session.user as Partial<User> | undefined
    if (
      typeof session.token !== 'string' ||
      !session.token ||
      !user ||
      typeof user.id !== 'number' ||
      typeof user.phone !== 'string' ||
      typeof user.nickname !== 'string' ||
      !['USER', 'ORGANIZER'].includes(user.role || '')
    ) {
      return null
    }
    return session as LoginResponse
  } catch {
    return null
  }
}

export function writeSession(session: LoginResponse): void {
  sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
}

export function removeSession(): void {
  sessionStorage.removeItem(SESSION_KEY)
}
