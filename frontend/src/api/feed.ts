import { request } from '@/utils/request'

export interface FeedItem {
  unread: boolean
  id: number
  eventId: number
  organizerId: number
  nickname: string
  avatar?: string
  publishedAt: number
  title: string
  poster?: string
  category: string
  theme: string
  city: string
  venue: string
  startsAt: string
}

export interface FeedCursor {
  maxTime: number
  offset: number
}

interface FeedPage extends FeedCursor {
  items: FeedItem[]
  hasMore: boolean
}

export function getFeed(cursor?: FeedCursor) {
  return request<FeedPage>({ url: '/feed', params: cursor })
}

export function getUnread() {
  return request<number>({ url: '/feed/unread' })
}

export function markRead(ids: number[]) {
  return request<void>({ url: '/feed/read', method: 'POST', data: ids })
}

// 原生 EventSource 不能自定义 Authorization。流式 Fetch 与普通 API 使用相同的代理前缀。
export async function readStream(
  token: string,
  signal: AbortSignal,
  onEvent: (name: string) => void,
) {
  const base = import.meta.env.VITE_API_BASE_URL || '/api'
  const response = await fetch(base + '/feed/stream', {
    headers: { Authorization: 'Bearer ' + token, Accept: 'text/event-stream' },
    cache: 'no-store',
    signal,
  })
  if (response.status === 401 || response.status === 403) return false
  if (
    !response.ok ||
    !response.body ||
    !response.headers.get('content-type')?.includes('text/event-stream')
  ) {
    throw new Error('无法建立动态连接')
  }
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
  let pending = ''
  try {
    while (!signal.aborted) {
      const { done, value } = await reader.read()
      if (done) break
      // 一个网络块可能含半条或多条事件。保留最后一个未完成的片段。
      pending += value
      const frames = pending.split(/\r?\n\r?\n/)
      pending = frames.pop() || ''
      for (const frame of frames) {
        const name = frame.match(/^event: *(.*)$/m)?.[1]?.trim()
        if (name) onEvent(name)
      }
    }
  } finally {
    reader.releaseLock()
  }
  return true
}
