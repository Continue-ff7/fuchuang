<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getEvent } from '@/api/event'
import { createOrder } from '@/api/order'
import { useUserStore } from '@/stores/modules/user'
import { date, money } from '@/utils/format'
import type { Event } from '@/types/event'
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
let requestKey = crypto.randomUUID()
let timer: ReturnType<typeof setInterval> | undefined

const ticket = computed(() => event.value?.tickets.find((type) => type.id === selected.value))
const saleOpen = computed(
  () =>
    event.value &&
    now.value >= new Date(event.value.sale_starts_at).getTime() &&
    now.value < new Date(event.value.sale_ends_at).getTime(),
)

onMounted(async () => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
  try {
    event.value = await getEvent(Number(route.params.id))
    selected.value = event.value.tickets[0]?.id || 0
  } catch (cause) {
    error.value = (cause as Error).message
  }
})

onUnmounted(() => clearInterval(timer))

async function book() {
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
    const result = await createOrder({
      ticketTypeId: selected.value,
      quantity: quantity.value,
      requestKey,
    })
    await router.push({ name: 'orders', query: { open: result.id } })
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}

function changed() {
  requestKey = crypto.randomUUID()
  quantity.value = Math.min(quantity.value, ticket.value?.per_user_limit || 1)
}

function selectTicket(id: number) {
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
      <div class="detail-grid">
        <div>
          <Poster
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
            <dd>{{ event.organizer_name }}</dd>
          </dl>
          <h3>选择票种</h3>
          <button
            v-for="t in event.tickets"
            :key="t.id"
            class="ticket-option"
            :class="{ selected: selected === t.id }"
            @click="selectTicket(t.id)"
          >
            <span>
              <b>{{ t.name }}</b>
              <small>余 {{ t.available_stock }} 张 · 每人限 {{ t.per_user_limit }} 张</small>
            </span>
            <strong>¥{{ money(t.price_cents) }}</strong>
          </button>
          <div
            v-if="!userStore.isOrganizer"
            class="quantity"
          >
            <span>购买数量</span>
            <input
              v-model.number="quantity"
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
            :disabled="busy || !ticket || ticket.available_stock < quantity || !saleOpen"
            @click="book"
          >
            {{
              busy
                ? '正在预占…'
                : !saleOpen
                  ? '当前不在售票时间'
                  : ticket && ticket.available_stock < quantity
                    ? '余票不足'
                    : '立即购票 ↗'
            }}
          </button>
          <p
            v-if="!userStore.isOrganizer"
            class="helper"
          >
            下单后保留名额，支付成功即可查看电子票。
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
