import axios, { type AxiosError, type AxiosRequestConfig } from 'axios'
import { pinia } from '@/stores'
import { useUserStore } from '@/stores/modules/user'
import type { Result } from '@/types/result'

export class ApiError extends Error {
  constructor(
    message: string,
    public readonly status?: number,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

let unauthorizedHandler: (() => void) | undefined

export function setUnauthorizedHandler(handler: () => void): void {
  unauthorizedHandler = handler
}

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
})

http.interceptors.request.use((config) => {
  const store = useUserStore(pinia)
  if (store.token) config.headers.set('Authorization', `Bearer ${store.token}`)
  return config
})

http.interceptors.response.use(
  (response) => {
    const result = response.data as Result<unknown> | undefined
    if (!result || typeof result.success !== 'boolean') {
      throw new ApiError('服务响应格式异常，请确认后端已更新', response.status)
    }
    if (!result.success)
      throw new ApiError(result.errorMsg || '操作失败，请稍后重试', response.status)
    return response
  },
  (error: AxiosError<Result<unknown>>) => {
    const status = error.response?.status
    const loginRequest = [
      '/auth/login',
      '/auth/register',
      '/auth/sms-login',
      '/auth/code',
    ].includes(error.config?.url || '')
    if (status === 401 && !loginRequest) {
      useUserStore(pinia).clearSession()
      unauthorizedHandler?.()
    }
    let message = error.response?.data?.errorMsg
    if (!message) {
      if (error.code === 'ECONNABORTED') message = '请求超时，请稍后重试'
      else if (!error.response) message = '连接服务失败，请确认后端和代理地址'
      else message = `请求失败（${status}），请稍后重试`
    }
    return Promise.reject(new ApiError(message, status))
  },
)

export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await http.request<Result<T>>(config)
  return response.data.data as T
}
