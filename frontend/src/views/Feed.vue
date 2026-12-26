<script setup lang="ts">
import { onMounted, onUnmounted, ref, nextTick } from 'vue'
import { useFeedStore } from '@/stores/modules/feed'
import { useUserStore } from '@/stores/modules/user'
import { markRead, getFeed, type FeedCursor, type FeedItem } from '@/api/feed'
import UserAvatar from '@/components/UserAvatar.vue'
import Poster from '@/components/Poster.vue'
import { date } from '@/utils/format'

const notices = useFeedStore()
const user = useUserStore()
const list = ref<HTMLElement>()
let cards: IntersectionObserver | undefined
let timer: number | undefined
const pending = new Set<number>()
const readError = ref(false)
const owner = user.token

// 只有进入可见区域的卡片才报已读。每批最多 30 条，失败允许重试。
async function flush() {
  if (document.hidden || owner !== user.token || !pending.size) return
  const ids = Array.from(pending).slice(0, 30)
  ids.forEach((id) => pending.delete(id))
  try {
    await markRead(ids)
    if (owner !== user.token) return
    items.value.forEach((item) => {
      if (ids.includes(item.id)) item.unread = false
    })
    readError.value = false
    void notices.sync()
    if (pending.size) void flush()
  } catch {
    ids.forEach((id) => pending.add(id))
    readError.value = true
  }
}

function markOne(id: number) {
  pending.add(id)
  void flush()
}

function watchCards() {
  cards?.disconnect()
  list.value?.querySelectorAll('[data-unread]').forEach((el) => cards?.observe(el))
  if (!document.hidden) void flush()
}

const items = ref<FeedItem[]>([])
const busy = ref(false)
const error = ref('')
const more = ref(false)
const sentinel = ref<HTMLElement>()
let cursor: FeedCursor | undefined
let observer: IntersectionObserver | undefined
let retryRefresh = false

// 首屏或刷新不带游标。只有请求成功后才推进游标，失败可重试同一页。
async function load(refresh = false) {
  if (busy.value || (!refresh && !more.value)) return
  busy.value = true
  error.value = ''
  retryRefresh = refresh
  try {
    const page = await getFeed(refresh ? undefined : cursor)
    const existing = refresh ? [] : items.value
    const seen = new Set(existing.map((item) => item.id))
    items.value = existing.concat(page.items.filter((item) => !seen.has(item.id)))
    cursor = { maxTime: page.maxTime, offset: page.offset }
    more.value = page.hasMore
    if (refresh) {
      notices.fresh = notices.toast = false
      window.scrollTo(0, 0)
      void notices.sync()
    }
    await nextTick()
    watchCards()
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  document.addEventListener('visibilitychange', watchCards)
  if ('IntersectionObserver' in window) {
    cards = new IntersectionObserver(
      (entries) => {
        if (document.hidden) return
        for (const entry of entries) {
          if (!entry.isIntersecting || entry.intersectionRatio < 0.35) continue
          const id = entry.target.getAttribute('data-unread')
          if (id) pending.add(Number(id))
          cards?.unobserve(entry.target)
        }
        window.clearTimeout(timer)
        timer = window.setTimeout(flush, 180)
      },
      { threshold: 0.35 },
    )
  }
  load(true)
  // 接近列表末尾时预取下一页，同时保留按钮供键盘操作或不支持观察器的浏览器使用。
  if ('IntersectionObserver' in window && sentinel.value) {
    observer = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting && !error.value) load()
      },
      { rootMargin: '180px' },
    )
    observer.observe(sentinel.value)
  }
})
onUnmounted(() => {
  window.clearTimeout(timer)
  void flush()
  cards?.disconnect()
  observer?.disconnect()
  document.removeEventListener('visibilitychange', watchCards)
})
</script>

<template>
  <section
    ref="list"
    class="page-width inner-page timeline"
  >
    <div class="heading">
      <div>
        <p class="eyebrow">FOLLOWING / 关注的主办方</p>
        <h1>关注动态</h1>
      </div>
      <button
        class="outline"
        :disabled="busy"
        @click="load(true)"
      >
        刷新动态
      </button>
    </div>
    <button
      v-if="notices.fresh"
      class="feed-banner"
      :disabled="busy"
      @click="load(true)"
    >
      ↑ 有新动态，点击查看 · {{ notices.unread }} 条未读
    </button>
    <p
      v-if="!notices.connected"
      class="muted"
    >
      实时提醒连接中，可手动刷新动态。
    </p>
    <button
      v-if="readError"
      class="outline"
      @click="flush"
    >
      已读同步失败，点击重试
    </button>
    <div
      v-if="!items.length && !busy && !error"
      class="panel empty"
    >
      <h2>还没有新动态</h2>
      <p class="muted">关注主办方后，他们新发布的活动会出现在这里。</p>
      <RouterLink
        to="/"
        class="button"
      >
        发现现场 ↗
      </RouterLink>
      <RouterLink
        to="/me"
        class="outline"
      >
        查看我的关注
      </RouterLink>
    </div>
    <article
      v-for="item in items"
      :key="item.id"
      :data-unread="item.unread ? item.id : undefined"
      class="panel entry"
    >
      <div class="byline">
        <RouterLink :to="'/profiles/' + item.organizerId">
          <UserAvatar
            role="ORGANIZER"
            :avatar="item.avatar"
            :nickname="item.nickname"
          />
          <strong>{{ item.nickname }}</strong>
        </RouterLink>
        <button
          v-if="item.unread"
          class="text-button"
          @click="markOne(item.id)"
        >
          标为已读
        </button>
        <small class="muted">{{ date(new Date(item.publishedAt).toISOString()) }} 发布</small>
      </div>
      <RouterLink
        class="story"
        :to="'/events/' + item.eventId"
      >
        <Poster
          :path="item.poster"
          :title="item.title"
          :category="item.category"
          :theme="item.theme"
        />
        <div>
          <p class="eyebrow">{{ item.category }} · {{ item.city }}</p>
          <h2>{{ item.title }}</h2>
          <p class="muted">{{ date(item.startsAt) }} 开场 · {{ item.venue }}</p>
          <strong>查看活动 ↗</strong>
        </div>
      </RouterLink>
    </article>
    <div
      ref="sentinel"
      class="end"
      aria-live="polite"
    >
      <p v-if="busy">正在加载动态…</p>
      <div
        v-else-if="error"
        class="message error"
        role="alert"
      >
        {{ error }}
        <button
          class="outline"
          @click="load(retryRefresh)"
        >
          重试
        </button>
      </div>
      <button
        v-else-if="more"
        class="outline"
        @click="load()"
      >
        加载更多
      </button>
      <p
        v-else-if="items.length"
        class="muted"
      >
        已看完全部动态
      </p>
    </div>
  </section>
</template>

<style scoped>
.feed-banner {
  position: sticky;
  top: 12px;
  z-index: 3;
  width: 100%;
  margin-top: 20px;
  padding: 14px;
  border: 0;
  border-radius: 12px;
  color: var(--ink);
  background: var(--accent);
  font-weight: 700;
  cursor: pointer;
}
.timeline {
  max-width: 820px;
}
.heading,
.byline,
.byline a {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.heading,
.byline {
  justify-content: space-between;
}
.heading h1 {
  margin: 0;
  font-size: clamp(32px, 5vw, 52px);
}
.entry,
.empty {
  margin-top: 24px;
  padding: clamp(16px, 3vw, 28px);
  overflow-wrap: anywhere;
}
.story {
  display: grid;
  grid-template-columns: 38% 1fr;
  align-items: center;
  gap: 24px;
  margin-top: 20px;
}
.story h2 {
  margin: 8px 0;
}
.story:hover h2 {
  text-decoration: underline;
}
.empty a {
  margin: 8px 10px 0 0;
}
.end {
  text-align: center;
  padding: 24px 0;
}
@media (max-width: 600px) {
  .story {
    grid-template-columns: 1fr;
    gap: 12px;
  }
}
</style>
