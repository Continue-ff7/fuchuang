<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import QRCode from 'qrcode'
import { getOrders, getOrder, payOrder, cancelOrder } from '@/api/order'
import { date, money, statusName } from '@/utils/format'
import type { Order } from '@/types/order'

const route = useRoute()
const orders = ref<Order[]>([])
const active = ref<Order>()
const filter = ref('')
const error = ref('')
const loading = ref(true)
const busy = ref(false)
const qr = ref<Record<string, string>>({})
const now = ref(Date.now())
let timer: ReturnType<typeof setInterval> | undefined

const visible = computed(() =>
  orders.value.filter((order) => !filter.value || order.status === filter.value),
)

async function load() {
  error.value = ''
  try {
    orders.value = await getOrders()
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    loading.value = false
  }
}

async function open(id: string) {
  error.value = ''
  try {
    active.value = await getOrder(id)
    qr.value = {}
    for (const ticket of active.value.tickets || []) {
      qr.value[ticket.id] = await QRCode.toDataURL(ticket.code, { width: 180, margin: 1 })
    }
  } catch (cause) {
    error.value = (cause as Error).message
  }
}

async function action(order: Order, operation: 'pay' | 'cancel') {
  if (operation === 'cancel' && !window.confirm('确认取消订单并释放名额？')) return
  busy.value = true
  error.value = ''
  try {
    let message: string | undefined
    if (operation === 'pay') {
      message = (await payOrder(order.id)).message
    } else {
      await cancelOrder(order.id)
    }
    await load()
    await open(order.id)
    if (message) error.value = message
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}

function remaining(order: Order) {
  const seconds = Math.max(0, Math.floor((new Date(order.expires_at).getTime() - now.value) / 1000))
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

async function copyCode(code: string) {
  try {
    await navigator.clipboard.writeText(code)
  } catch {
    error.value = '复制失败，请手动选择票码'
  }
}

onMounted(async () => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
  await load()
  if (typeof route.query.open === 'string') await open(route.query.open)
})

onUnmounted(() => clearInterval(timer))
</script>
<template>
  <section class="page-width inner-page">
    <div class="section-heading">
      <div>
        <p class="eyebrow">期待下一次相遇</p>
        <h1>我的票夹</h1>
      </div>
      <button
        class="outline"
        @click="load"
      >
        刷新订单
      </button>
    </div>
    <div class="filters">
      <button
        v-for="s in ['', 'PENDING', 'PAID', 'CLOSED']"
        :key="s"
        :class="{ active: filter === s }"
        @click="filter = s"
      >
        {{ statusName[s] || '全部订单' }}
      </button>
    </div>
    <p
      v-if="error"
      class="message error"
      role="alert"
    >
      {{ error }}
    </p>
    <p
      v-if="loading"
      class="empty"
    >
      正在加载票夹…
    </p>
    <div
      v-else-if="!visible.length"
      class="empty"
    >
      票夹还是空的。
      <RouterLink to="/">去发现下一场 ↗</RouterLink>
    </div>
    <div class="order-list">
      <article
        v-for="order in visible"
        :key="order.id"
        class="order-card panel"
      >
        <div class="order-icon">票</div>
        <div class="order-info">
          <span
            class="status"
            :class="order.status"
          >
            {{ statusName[order.status] }}
          </span>
          <h3>{{ order.event_title }}</h3>
          <p class="muted">{{ date(order.starts_at) }} · {{ order.venue }}</p>
          <p>
            {{ order.sale_mode === 'SECKILL' ? '【秒杀】' : '' }}{{ order.ticket_name }} ×
            {{ order.quantity }}
            <span
              v-if="order.status === 'PENDING'"
              class="countdown"
            >
              待支付 {{ remaining(order) }}
            </span>
          </p>
        </div>
        <div class="order-actions">
          <strong>¥{{ money(order.amount_cents) }}</strong>
          <button
            class="outline"
            @click="open(order.id)"
          >
            查看{{ order.status === 'PAID' ? '电子票' : '订单' }} ↗
          </button>
        </div>
      </article>
    </div>
  </section>
  <div
    v-if="active"
    class="modal-backdrop"
    @click.self="active = undefined"
  >
    <section
      class="modal panel"
      role="dialog"
      aria-modal="true"
      aria-label="订单详情"
    >
      <button
        class="close"
        aria-label="关闭"
        @click="active = undefined"
      >
        ×
      </button>
      <p class="eyebrow">{{ statusName[active.status] }}</p>
      <h2>{{ active.event_title }}</h2>
      <p>{{ date(active.starts_at) }} · {{ active.venue }}</p>
      <p class="muted">
        {{ active.sale_mode === 'SECKILL' ? '【秒杀】' : '' }}{{ active.ticket_name }} ×
        {{ active.quantity }} · 合计 ¥{{ money(active.amount_cents) }}
      </p>
      <p class="order-number">订单 {{ active.id }}</p>
      <template v-if="active.status === 'PENDING'">
        <div class="notice">
          <b>名额保留中 {{ remaining(active) }}</b>
          <p>这里使用模拟支付，点击后会生成真实的本地电子票记录。</p>
        </div>
        <div class="button-row">
          <button
            class="button"
            :disabled="busy"
            @click="action(active, 'pay')"
          >
            模拟支付 ¥{{ money(active.amount_cents) }}
          </button>
          <button
            class="outline"
            :disabled="busy"
            @click="action(active, 'cancel')"
          >
            取消订单
          </button>
        </div>
      </template>
      <div
        v-for="ticket in active.tickets"
        :key="ticket.id"
        class="digital-ticket"
      >
        <span
          class="status"
          :class="ticket.status"
        >
          {{ statusName[ticket.status] }}
        </span>
        <img
          v-if="qr[ticket.id]"
          :src="qr[ticket.id]"
          alt="电子票核销二维码"
        />
        <code>{{ ticket.code }}</code>
        <button
          class="text-button"
          @click="copyCode(ticket.code)"
        >
          复制票码
        </button>
        <small>开场前两小时至活动结束前可由主办方核销</small>
      </div>
      <p
        v-if="active.status === 'CLOSED'"
        class="notice"
      >
        订单已关闭，预占名额已释放。
      </p>
      <p
        v-if="error"
        class="message error"
      >
        {{ error }}
      </p>
    </section>
  </div>
</template>
