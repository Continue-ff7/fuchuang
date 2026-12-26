import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getCurrentUser, login, loginBySms, logout, register } from '@/api/auth'
import type { LoginRequest, LoginResponse, RegisterRequest, User } from '@/types/auth'
import type { SmsLoginRequest } from '@/types/auth'
import { readSession, removeSession, writeSession } from '@/utils/storage'

export const useUserStore = defineStore('user', () => {
  const saved = readSession()
  const token = ref(saved?.token || '')
  const user = ref<User | null>(saved?.user || null)
  const initialized = ref(false)
  const isOrganizer = computed(() => user.value?.role === 'ORGANIZER')
  let initialization: Promise<void> | undefined

  function applySession(session: LoginResponse): void {
    token.value = session.token
    user.value = session.user
    initialized.value = true
    writeSession(session)
  }

  function clearSession(): void {
    token.value = ''
    user.value = null
    initialized.value = true
    removeSession()
  }

  async function signIn(data: LoginRequest): Promise<void> {
    applySession(await login(data))
  }

  async function signUp(data: RegisterRequest): Promise<void> {
    applySession(await register(data))
  }

  async function signInBySms(data: SmsLoginRequest): Promise<void> {
    applySession(await loginBySms(data))
  }

  async function signOut(): Promise<void> {
    try {
      if (token.value) await logout()
    } finally {
      clearSession()
    }
  }

  async function initialize(): Promise<void> {
    if (initialized.value) return
    if (initialization) return initialization
    initialization = (async () => {
      try {
        if (token.value) {
          user.value = await getCurrentUser()
          writeSession({ token: token.value, user: user.value })
        }
      } catch {
        clearSession()
      } finally {
        initialized.value = true
        initialization = undefined
      }
    })()
    return initialization
  }

  return {
    token,
    user,
    initialized,
    applySession,
    isOrganizer,
    signIn,
    signUp,
    signInBySms,
    signOut,
    initialize,
    clearSession,
  }
})
