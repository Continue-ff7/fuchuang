<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '@/utils/request'
import { getEvent } from '@/api/event'
import { createOrder, getOrder } from '@/api/order'
import { submitEarly, getEarlyResult, currentEarly, type EarlyResult } from '@/api/seckill'
import type { Order } from '@/types/order'
import { useUserStore } from '@/stores/modules/user'
import { date, money } from '@/utils/format'
import type { Event } from '@/types/event'
import UserAvatar from '@/components/UserAvatar.vue'
import Poster from '@/components/Poster.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const event = ref<Event>()
const error = ref('')
const busy = ref(false)
const selected = ref(0)
const quantity = ref(1)
const now = ref(Date.now())
const waiting = ref('')
let disposed = false
let requestKey = crypto.randomUUID()
let timer: ReturnType<typeof setInterval> | undefined

const ticket = computed(() => event.value?.tickets.find((type) => type.id === selected.value))
const opens = computed(() => ticket.value?.sale_starts_at || event.value?.sale_starts_at || '')
const closes = computed(() => ticket.value?.sale_ends_at || event.value?.sale_ends_at || '')
const activeOrder = ref<Order>()
const existing = computed(() => (ticket.value?.early_bird ? activeOrder.value : undefined))
const countdown = computed(() => {
  if (!event.value) return ''
  const left = Math.ceil((Date.parse(opens.value) - now.value) / 1000)
  if (left <= 0) return ''
  return [Math.floor(left / 3600), Math.floor(left / 60) % 60, left % 60]
    .map((n) => String(n).padStart(2, '0'))
    .join(':')
})
const saleOpen = computed(
  () =>
    event.value &&
    now.value >= new Date(opens.value).getTime() &&
    now.value < new Date(closes.value).getTime(),
)

onMounted(async () => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
  try {
    event.value = await getEvent(Number(route.params.id))
    selected.value = event.value.tickets[0]?.id || 0
    const early = event.value.tickets.find((t) => t.early_bird)
    // 已受理的资格以服务端为准，本地只保留网络中断时的重试编号。
    if (early && userStore.user && !userStore.isOrganizer) {
      busy.value = true
      const current = await currentEarly(early.id)
      if (disposed) return
      if (current) {
        selected.value = early.id
        if (current.state === 'PENDING') return await track(current)
        if (current.orderId) {
          sessionStorage.removeItem(storageKey(early.id))
          const order = await getOrder(current.orderId)
          if (order.status !== 'CLOSED') activeOrder.value = order
          return
        }
      }
      const saved = sessionStorage.getItem(storageKey(early.id))
      if (saved) {
        selected.value = early.id
        const attempt = JSON.parse(saved)
        requestKey = attempt.key
        if (attempt.id) {
          busy.value = true
          try {
            await track(await getEarlyResult(attempt.id))
          } finally {
            busy.value = false
          }
        } else error.value = '上次提交结果未确认，请查看订单或用原编号重试。'
      }
    }
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
})

onUnmounted(() => {
  disposed = true
  clearInterval(timer)
})

function storageKey(id: number) {
  return 'early:' + userStore.user?.id + ':' + id
}

// 一次只发出一个查询，离开页面后停止；刷新可继续查询。
async function track(result: EarlyResult) {
  const key = storageKey(selected.value)
  const owner = userStore.user?.id
  sessionStorage.setItem(key, JSON.stringify({ key: requestKey, id: result.id }))
  busy.value = true
  try {
    while (result.state === 'PENDING') {
      waiting.value = '申请已受理，正在确认订单。刷新本页可继续查询。'
      await new Promise((resolve) => setTimeout(resolve, 1500))
      if (disposed || owner !== userStore.user?.id) return
      result = await getEarlyResult(result.id)
    }
    if (disposed || owner !== userStore.user?.id) return
    sessionStorage.removeItem(key)
    requestKey = crypto.randomUUID()
    if (result.state === 'DONE' && result.orderId) {
      await router.push({ name: 'orders', query: { open: result.orderId } })
    } else {
      error.value = result.reason || '订单已关闭，售票期间有余票可重新抢购。'
    }
  } finally {
    waiting.value = ''
    busy.value = false
  }
}

async function book() {
  if (busy.value) return
  if (userStore.isOrganizer) {
    error.value = '主办方账号仅管理活动，购票请使用用户账号'
    return
  }
  if (!userStore.token) {
    await router.push({ name: 'login', query: { redirect: route.fullPath } })
    return
  }
  if (!Number.isInteger(quantity.value) || quantity.value < 1) {
    error.value = '请输入有效的购票数量'
    return
  }
  busy.value = true
  error.value = ''
  try {
    if (existing.value) {
      await router.push({ name: 'orders', query: { open: existing.value.id } })
      return
    }
    if (ticket.value?.early_bird) {
      const key = storageKey(selected.value)
      const saved = JSON.parse(sessionStorage.getItem(key) || '{}')
      requestKey = saved.key || requestKey
      if (saved.id) return await track(await getEarlyResult(saved.id))
      sessionStorage.setItem(key, JSON.stringify({ key: requestKey }))
      const application = await submitEarly({
        ticketTypeId: selected.value,
        quantity: 1,
        requestKey,
      })
      return await track(application)
    }
    const result = await createOrder({
      ticketTypeId: selected.value,
      quantity: quantity.value,
      requestKey,
    })
    await router.push({ name: 'orders', query: { open: result.id } })
  } catch (cause) {
    error.value =
      cause instanceof ApiError && (!cause.status || cause.status >= 500)
        ? '暂时无法确认订单结果，请先查看我的订单。留在本页重试会使用原请求编号。'
        : (cause as Error).message
  } finally {
    busy.value = false
  }
}

function changed() {
  requestKey = crypto.randomUUID()
  quantity.value = ticket.value?.early_bird
    ? 1
    : Math.min(quantity.value, ticket.value?.per_user_limit || 1)
}

function selectTicket(id: number) {
  if (busy.value || selected.value === id) return
  error.value = ''
  selected.value = id
  changed()
}
</script>
<template>
  <section class="page-width detail-page">
    <RouterLink
      to="/"
      class="back-link"
    >
      ← 返回发现现场
    </RouterLink>
    <p
      v-if="!event && !error"
      class="empty"
    >
      正在加载活动…
    </p>
    <p
      v-if="error"
      class="message error"
    >
      {{ error }}
    </p>
    <template v-if="event">
      <p
        v-if="event.status === 'OFFLINE'"
        class="notice"
      >
        已下架 · 仅主办方可预览，已停止新购票。
      </p>
      <div class="detail-grid">
        <div>
          <Poster
            :path="event.poster"
            :draft="event.status !== 'PUBLISHED'"
            :theme="event.theme"
            :category="event.category"
            :title="event.title"
          />
          <div class="detail-copy">
            <p class="eyebrow">关于这场相遇</p>
            <h2>活动介绍</h2>
            <p class="description">{{ event.description }}</p>
            <div class="notice">
              <b>购票须知</b>
              <p>
                本场为无选座电子票。下单后请在规定时间内完成模拟支付，每张票仅限核销一次。到场前请妥善保管票码。
              </p>
            </div>
          </div>
        </div>
        <aside class="booking panel">
          <span class="tag">{{ event.category }} · {{ event.city }}</span>
          <h1>{{ event.title }}</h1>
          <dl>
            <dt>活动时间</dt>
            <dd>{{ date(event.starts_at) }} — {{ date(event.ends_at) }}</dd>
            <dt>现场地点</dt>
            <dd>
              {{ event.venue }}
              <small>{{ event.address }}</small>
            </dd>
            <dt>主办方</dt>
            <dd>
              <RouterLink
                :to="'/profiles/' + event.organizer_id"
                style="display: inline-flex; align-items: center; gap: 8px"
              >
                <UserAvatar
                  :nickname="event.organizer_name"
                  role="ORGANIZER"
                  :avatar="event.organizer_avatar"
                />
                {{ event.organizer_name }} ↗
              </RouterLink>
            </dd>
          </dl>
          <h3>选择票种</h3>
          <p
            v-if="waiting"
            class="notice"
            role="status"
          >
            {{ waiting }}
          </p>
          <button
            v-for="t in event.tickets"
            :key="t.id"
            class="ticket-option"
            :class="{ selected: selected === t.id }"
            @click="selectTicket(t.id)"
          >
            <span>
              <b>{{ t.name }}{{ t.early_bird ? ' · 限时秒杀' : '' }}</b>
              <small>
                {{ t.early_bird ? '参考余票' : '余' }} {{ t.available_stock }} 张 · 每人限
                {{ t.per_user_limit }} 张
              </small>
            </span>
            <strong>¥{{ money(t.price_cents) }}</strong>
          </button>
          <div
            v-if="ticket?.early_bird"
            class="notice"
          >
            <b>每人一单 · 每单一张</b>
            <p>取消或超时关闭后，售票期内有余票可再抢。已有订单可在「我的订单」查看。</p>
            <p>{{ date(opens) }} — {{ date(closes) }}</p>
          </div>
          <div
            v-else-if="!userStore.isOrganizer"
            class="quantity"
          >
            <span>购买数量</span>
            <input
              v-model.number="quantity"
              :disabled="busy"
              aria-label="购买数量"
              type="number"
              min="1"
              :max="ticket?.per_user_limit || 1"
              @change="changed"
            />
          </div>
          <div
            v-if="!userStore.isOrganizer"
            class="booking-total"
          >
            <span>合计</span>
            <strong>¥{{ money((ticket?.price_cents || 0) * quantity) }}</strong>
          </div>
          <button
            v-if="!userStore.isOrganizer"
            class="button full"
            :disabled="
              busy || !ticket || (!existing && (ticket.available_stock < quantity || !saleOpen))
            "
            @click="book"
          >
            {{
              busy
                ? ticket?.early_bird
                  ? '正在抢购，请等待订单确认…'
                  : '正在预占…'
                : existing
                  ? existing.status === 'PAID'
                    ? '已购票 · 查看电子票'
                    : '已有订单 · 去支付'
                  : !saleOpen
                    ? countdown
                      ? '距开售 ' + countdown
                      : '售票已结束'
                    : ticket && ticket.available_stock < quantity
                      ? '余票不足'
                      : ticket?.early_bird
                        ? '立即秒杀 ↗'
                        : '立即购票 ↗'
            }}
          </button>
          <p
            v-if="!userStore.isOrganizer"
            class="helper"
          >
            下单后保留名额，支付成功即可查看电子票。
            <RouterLink
              v-if="userStore.token"
              :to="{ name: 'orders' }"
            >
              查看我的订单
            </RouterLink>
          </p>
          <div
            v-else
            class="notice organizer-preview"
            role="status"
          >
            <b>主办方预览</b>
            <p>当前账号用于管理活动。购票请退出后使用用户账号登录。</p>
            <RouterLink
              to="/studio"
              class="outline"
            >
              返回主办方工作台
            </RouterLink>
          </div>
        </aside>
      </div>
    </template>
  </section>
</template>
