import { ref } from 'vue'
import { defineStore } from 'pinia'
import { useUserStore } from './user'
import { getUnread, readStream } from '@/api/feed'

export const useFeedStore = defineStore('feed', () => {
  const user = useUserStore()
  const unread = ref(0)
  const connected = ref(false)
  const fresh = ref(false)
  const toast = ref(false)
  let revision = 0
  let signalPending = false
  let toastTimer: number | undefined

  // 多标签页、重连与已读请求可能交错，迟到的老响应不得覆盖新数字。
  async function sync(notify = false) {
    if (user.user?.role !== 'USER') return
    if (notify) signalPending = true
    const current = ++revision
    try {
      const count = await getUnread()
      if (current !== revision) return
      if (signalPending && count > unread.value) {
        fresh.value = true
        toast.value = true
        window.clearTimeout(toastTimer)
        toastTimer = window.setTimeout(() => (toast.value = false), 5500)
      }
      signalPending = false
      unread.value = count
      if (!count) fresh.value = toast.value = false
    } catch {
      // 网络恢复、下一条事件或页面重新可见时再同步。
    }
  }

  // 一个登录会话一个连接。切换账号、退出、组件卸载时统一终止并取消重试。
  function connect(token: string) {
    let stopped = false
    let delay = 1000
    let retry: number | undefined
    let watchdog: number | undefined
    let controller: AbortController | undefined
    let opened = false
    const visible = () => {
      if (!document.hidden) void sync(true)
    }
    document.addEventListener('visibilitychange', visible)
    void sync()
    async function open() {
      if (stopped) return
      const session = new AbortController()
      controller = session
      function heartbeat() {
        window.clearTimeout(watchdog)
        watchdog = window.setTimeout(() => session.abort(), 75000)
      }
      heartbeat()
      try {
        const allowed = await readStream(token, session.signal, (name) => {
          if (stopped) return
          heartbeat()
          connected.value = true
          delay = 1000
          if (name === 'ready') {
            void sync(opened)
            opened = true
          } else if (name === 'feed' || name === 'sync') {
            void sync(name === 'feed')
          }
        })
        if (!allowed && !stopped) {
          if (user.token === token) user.clearSession()
          return
        }
      } catch {
        // 掉线后指数退避，主动关闭时不再重连。
      } finally {
        window.clearTimeout(watchdog)
      }
      if (!stopped) {
        connected.value = false
        retry = window.setTimeout(open, delay)
        delay = Math.min(delay * 2, 30000)
      }
    }
    void open()
    return () => {
      stopped = true
      revision++
      signalPending = false
      controller?.abort()
      window.clearTimeout(retry)
      window.clearTimeout(watchdog)
      window.clearTimeout(toastTimer)
      document.removeEventListener('visibilitychange', visible)
      unread.value = 0
      connected.value = fresh.value = toast.value = false
    }
  }
  return { unread, connected, fresh, toast, sync, connect }
})
