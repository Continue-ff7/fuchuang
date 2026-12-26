<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { getEvents, getHotEvents } from '@/api/event'
import { date, money } from '@/utils/format'
import type { Event } from '@/types/event'
import Poster from '@/components/Poster.vue'

const events = ref<Event[]>([])
const hotEvents = ref<Event[]>([])
const hotError = ref('')
const hotLoading = ref(true)
const category = ref('')
const keyword = ref('')
const loading = ref(true)
const error = ref('')
let loadVersion = 0

async function load() {
  const version = ++loadVersion
  loading.value = true
  error.value = ''
  try {
    const result = await getEvents({ category: category.value, keyword: keyword.value })
    if (version === loadVersion) events.value = result
  } catch (cause) {
    if (version === loadVersion) error.value = (cause as Error).message
  } finally {
    if (version === loadVersion) loading.value = false
  }
}

function choose(value: string) {
  category.value = value
  void load()
}

/** 热门区独立加载，失败不影响分类搜索和普通活动列表。 */
async function loadHot() {
  hotLoading.value = true
  hotError.value = ''
  try {
    hotEvents.value = await getHotEvents()
  } catch (cause) {
    hotError.value = (cause as Error).message
  } finally {
    hotLoading.value = false
  }
}

onMounted(() => {
  void load()
  void loadHot()
})
</script>
<template>
  <section class="hero page-width">
    <div class="hero-copy">
      <p class="eyebrow">上海 · 城市生活提案</p>
      <h1>
        好生活，
        <br />
        在
        <span>现场。</span>
      </h1>
      <p class="hero-description">
        音乐、展览、笑声，还有新的相遇。
        <br />
        发现值得出门的理由。
      </p>
      <a
        class="hero-link"
        href="#discover"
      >
        看看这座城市正在发生什么
        <span>↘</span>
      </a>
    </div>
    <div class="hero-art">
      <div class="hero-circle"></div>
      <div class="hero-lines"></div>
      <p>
        去感受
        <br />
        真实的
        <br />
        <em>共鸣</em>
      </p>
      <span>
        MAKE TIME
        <br />
        FOR A GOOD TIME.
      </span>
      <div class="hero-stamp">
        周末
        <br />
        有约 ↗
      </div>
    </div>
  </section>
  <section
    v-if="hotLoading || hotEvents.length || hotError"
    class="page-width discover hot-events"
    aria-labelledby="hot-events-heading"
  >
    <div class="section-heading">
      <div>
        <p class="eyebrow">提前安排你的下一场</p>
        <h2 id="hot-events-heading">热门现场</h2>
      </div>
      <span class="muted">精选城市活动</span>
    </div>
    <p
      v-if="hotError"
      class="message error"
      role="alert"
    >
      {{ hotError }}
      <button @click="loadHot">重新加载热门</button>
    </p>
    <p
      v-else-if="hotLoading"
      class="empty"
    >
      正在加载热门现场…
    </p>
    <div
      v-else
      class="event-grid"
    >
      <RouterLink
        v-for="event in hotEvents"
        :key="event.id"
        :to="`/events/${event.id}`"
        class="event-card"
      >
        <Poster
          :path="event.poster"
          :draft="event.status === 'DRAFT'"
          :theme="event.theme"
          :category="event.category"
          :title="event.title"
        />
        <div class="card-meta">
          <span class="hot-badge">热门推荐</span>
          <span>{{ event.city }}</span>
        </div>
        <h3>{{ event.title }}</h3>
        <p class="muted">{{ date(event.starts_at) }} · {{ event.venue }}</p>
        <div class="card-bottom">
          <span>
            <b>¥{{ money(event.min_price_cents) }}</b>
            起
          </span>
          <span class="card-arrow">↗</span>
        </div>
      </RouterLink>
    </div>
  </section>
  <section
    id="discover"
    class="page-width discover"
  >
    <div class="section-heading">
      <div>
        <p class="eyebrow">找到你的下一场</p>
        <h2>正在发生</h2>
      </div>
      <form
        class="search"
        @submit.prevent="load"
      >
        <input
          v-model="keyword"
          aria-label="搜索活动或场馆"
          placeholder="搜索活动、场馆…"
          maxlength="100"
        />
        <button aria-label="搜索">↗</button>
      </form>
    </div>
    <div class="filters">
      <button
        v-for="item in ['', '音乐现场', '脱口秀', '展览', '沙龙']"
        :key="item"
        :class="{ active: category === item }"
        @click="choose(item)"
      >
        {{ item || '全部现场' }}
      </button>
    </div>
    <p
      v-if="error"
      class="message error"
    >
      {{ error }}
      <button @click="load">重新加载</button>
    </p>
    <div
      v-else-if="loading"
      class="empty"
    >
      正在寻找好现场…
    </div>
    <div
      v-else-if="!events.length"
      class="empty"
    >
      暂时没有符合条件的活动，换个关键词试试。
    </div>
    <div
      v-else
      class="event-grid"
    >
      <RouterLink
        v-for="event in events"
        :key="event.id"
        :to="`/events/${event.id}`"
        class="event-card"
      >
        <Poster
          :path="event.poster"
          :draft="event.status === 'DRAFT'"
          :theme="event.theme"
          :category="event.category"
          :title="event.title"
        />
        <div class="card-meta">
          <span>{{ event.category }}</span>
          <span
            v-if="event.hot"
            class="hot-badge"
          >
            热门
          </span>
          <span>{{ event.city }}</span>
        </div>
        <h3>{{ event.title }}</h3>
        <p class="muted">{{ date(event.starts_at) }} · {{ event.venue }}</p>
        <div class="card-bottom">
          <span>
            <b>¥{{ money(event.min_price_cents) }}</b>
            起
          </span>
          <span class="card-arrow">↗</span>
        </div>
      </RouterLink>
    </div>
  </section>
</template>
