<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  getOrganizerEvents,
  getOrganizerOrders,
  createEvent,
  publishEvent,
  setEventListed,
  checkInTicket,
} from '@/api/organizer'
import { date, money, statusName } from '@/utils/format'
import type { Event } from '@/types/event'
import type { Order } from '@/types/order'
import EventEditForm from '@/components/EventEditForm.vue'
import EventCopyForm from '@/components/EventCopyForm.vue'

import ImageUpload from '@/components/ImageUpload.vue'
import MediaImage from '@/components/MediaImage.vue'
const posterId = ref<string>()
const tab = ref('events')
const events = ref<Event[]>([])
// 已下架单独收纳，不影响日常活动管理。
const archived = computed(() => events.value.filter((e) => e.status === 'OFFLINE'))
const visibleEvents = computed(() =>
  tab.value === 'offline' ? archived.value : events.value.filter((e) => e.status !== 'OFFLINE'),
)
const orders = ref<Order[]>([])
const error = ref('')
const success = ref('')
const busy = ref(false)
const creating = ref(false)
const editingId = ref<number | null>(null)
const copyingId = ref<number | null>(null)
const code = ref('')

function selectTab(id: string) {
  tab.value = id
  error.value = ''
  success.value = ''
}

/** 打开独立编辑表单，组件自行加载该活动的最新信息。 */
function openEdit(id: number) {
  creating.value = false
  editingId.value = id
  copyingId.value = null
  error.value = ''
  success.value = ''
}

function toggleCreate() {
  creating.value = !creating.value
  editingId.value = null
  copyingId.value = null
}

function openCopy(id: number) {
  creating.value = false
  editingId.value = null
  copyingId.value = id
  error.value = ''
  success.value = ''
}

async function copied(event: Event) {
  copyingId.value = null
  tab.value = 'events'
  success.value = `已创建新草稿「${event.title}」，确认后可发布`
  await load()
}

/** 保存后只刷新不缓存的管理列表，让下一次公开详情请求触发缓存重建。 */
async function edited() {
  editingId.value = null
  success.value = '活动介绍已更新'
  await load()
}

function canEdit(event: Event) {
  return (
    event.status === 'DRAFT' ||
    (event.status === 'PUBLISHED' && new Date(event.ends_at).getTime() > Date.now())
  )
}

function canCopy(event: Event) {
  return (
    ['DRAFT', 'PUBLISHED', 'OFFLINE'].includes(event.status) &&
    new Date(event.ends_at).getTime() <= Date.now()
  )
}

function localInput(days: number, hour: number) {
  const value = new Date()
  value.setDate(value.getDate() + days)
  value.setHours(hour, 0, 0, 0)
  const local = new Date(value.getTime() - value.getTimezoneOffset() * 60000)
  return local.toISOString().slice(0, 16)
}

const form = reactive({
  title: '',
  category: '音乐现场',
  city: '上海',
  venue: '',
  address: '',
  description: '',
  startsAt: localInput(7, 19),
  endsAt: localInput(7, 21),
  saleStartsAt: localInput(0, 0),
  saleEndsAt: localInput(7, 18),
  early: false,
  earlyName: '早鸟票',
  earlyStart: '',
  earlyEnd: '',
  earlyPrice: 39,
  earlyStock: 20,
  ticketName: '普通票',
  price: 88,
  stock: 100,
  perUserLimit: 2,
})

const paid = computed(() => orders.value.filter((order) => order.status === 'PAID'))

async function load() {
  try {
    const [eventList, orderList] = await Promise.all([getOrganizerEvents(), getOrganizerOrders()])
    events.value = eventList
    orders.value = orderList
  } catch (cause) {
    error.value = (cause as Error).message
  }
}

async function create() {
  busy.value = true
  error.value = ''
  success.value = ''
  try {
    await createEvent({
      posterId: posterId.value,
      title: form.title,
      category: form.category,
      city: form.city,
      venue: form.venue,
      address: form.address,
      description: form.description,
      startsAt: form.startsAt + ':00',
      endsAt: form.endsAt + ':00',
      saleStartsAt: form.saleStartsAt + ':00',
      saleEndsAt: form.saleEndsAt + ':00',
      tickets: [
        ...(form.early
          ? [
              {
                name: form.earlyName.trim(),
                saleMode: 'SECKILL' as const,
                saleStartsAt: form.earlyStart || undefined,
                saleEndsAt: form.earlyEnd || undefined,
                priceCents: Math.round(form.earlyPrice * 100),
                stock: form.earlyStock,
                perUserLimit: 1,
              },
            ]
          : []),
        {
          name: form.ticketName,
          priceCents: Math.round(form.price * 100),
          stock: form.stock,
          perUserLimit: form.perUserLimit,
        },
      ],
    })
    creating.value = false
    tab.value = 'events'
    posterId.value = undefined
    success.value = '活动草稿已保存，发布后将在用户首页展示。'
    await load()
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}

async function publish(id: number) {
  busy.value = true
  error.value = ''
  success.value = ''
  try {
    await publishEvent(id)
    success.value = '活动已发布，发布时关注你的粉丝可在「关注动态」中查看。'
    await load()
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}

async function changeVisibility(event: Event) {
  const listed = event.status === 'OFFLINE'
  const action = listed ? '重新上架' : '下架'
  const hint = listed
    ? '恢复公开展示，沿用原售票时间和库存，不会重复发布动态。'
    : '从公开列表和关注动态中隐藏，停止新购票。已有订单仍可支付和核销，不会自动退款。稍后可在「已下架」中恢复。'
  if (busy.value || !window.confirm(`确认${action}「${event.title}」？\n\n${hint}`)) return
  busy.value = true
  error.value = success.value = ''
  try {
    await setEventListed(event.id, listed)
    if (editingId.value === event.id) editingId.value = null
    if (copyingId.value === event.id) copyingId.value = null
    event.status = listed ? 'PUBLISHED' : 'OFFLINE'
    success.value = listed ? '已恢复，可在活动管理中查看。' : '已移至「已下架」，可随时恢复。'
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}

async function checkIn() {
  busy.value = true
  error.value = ''
  success.value = ''
  try {
    const result = await checkInTicket(code.value.trim())
    success.value = result.message
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>
<template>
  <section class="page-width inner-page">
    <div class="section-heading">
      <div>
        <p class="eyebrow">让好现场发生</p>
        <h1>主办方工作台</h1>
        <RouterLink
          to="/me"
          class="text-button"
        >
          管理主页与头像 ↗
        </RouterLink>
      </div>
      <button
        class="button"
        :disabled="busy"
        @click="toggleCreate"
      >
        {{ creating ? '收起表单' : '+ 创建活动' }}
      </button>
    </div>
    <div class="stats">
      <div>
        <span>我的活动</span>
        <strong>{{ events.length }}</strong>
      </div>
      <div>
        <span>已支付订单（最近 100 笔）</span>
        <strong>{{ paid.length }}</strong>
      </div>
      <div>
        <span>订单金额（最近 100 笔）</span>
        <strong>¥{{ money(paid.reduce((sum, o) => sum + o.amount_cents, 0)) }}</strong>
      </div>
    </div>
    <p
      v-if="error"
      class="message error"
      role="alert"
    >
      {{ error }}
    </p>
    <p
      v-if="success"
      class="message success"
      role="status"
    >
      {{ success }}
    </p>
    <EventEditForm
      v-if="editingId !== null && tab === 'events'"
      :key="editingId"
      :event-id="editingId"
      @saved="edited"
      @saving-change="busy = $event"
      @cancel="editingId = null"
    />
    <EventCopyForm
      v-if="copyingId !== null && (tab === 'events' || tab === 'offline')"
      :key="copyingId"
      :event-id="copyingId"
      @copied="copied"
      @saving-change="busy = $event"
      @cancel="copyingId = null"
    />
    <form
      v-if="creating"
      class="panel event-form"
      @submit.prevent="create"
    >
      <h2>创建新活动</h2>
      <ImageUpload
        kind="poster"
        v-model="posterId"
      />
      <div class="form-grid">
        <label>
          活动名称
          <input
            v-model="form.title"
            required
            maxlength="100"
          />
        </label>
        <label>
          分类
          <select v-model="form.category">
            <option
              v-for="c in ['音乐现场', '脱口秀', '展览', '沙龙']"
              :key="c"
            >
              {{ c }}
            </option>
          </select>
        </label>
        <label>
          城市
          <input
            v-model="form.city"
            required
            maxlength="30"
          />
        </label>
        <label>
          场馆
          <input
            v-model="form.venue"
            required
            maxlength="100"
          />
        </label>
        <label class="span-two">
          详细地址
          <input
            v-model="form.address"
            required
            maxlength="200"
          />
        </label>
        <label>
          活动开始
          <input
            v-model="form.startsAt"
            type="datetime-local"
            required
          />
        </label>
        <label>
          活动结束
          <input
            v-model="form.endsAt"
            type="datetime-local"
            required
          />
        </label>
        <label>
          开售时间
          <input
            v-model="form.saleStartsAt"
            type="datetime-local"
            required
          />
        </label>
        <label>
          停售时间
          <input
            v-model="form.saleEndsAt"
            type="datetime-local"
            required
          />
        </label>
        <label class="span-two">
          活动介绍
          <textarea
            v-model="form.description"
            required
            maxlength="4000"
            rows="4"
          ></textarea>
        </label>
        <label>
          常规票种名称
          <input
            v-model="form.ticketName"
            required
            maxlength="40"
          />
        </label>
        <label>
          票价（元）
          <input
            v-model.number="form.price"
            type="number"
            min="0"
            max="100000"
            step="0.01"
            required
          />
        </label>
        <label>
          库存
          <input
            v-model.number="form.stock"
            type="number"
            min="1"
            max="100000"
            required
          />
        </label>
        <label>
          每人限购
          <input
            v-model.number="form.perUserLimit"
            type="number"
            min="1"
            max="10"
            required
          />
        </label>
        <label>
          <span>
            <input
              type="checkbox"
              style="width: auto"
              v-model="form.early"
            />
            加售限时秒杀票
          </span>
          <small>与常规票同时开售，库存独立，每人限一张。</small>
        </label>
        <template v-if="form.early">
          <label>
            秒杀票名
            <input
              v-model="form.earlyName"
              required
              maxlength="40"
            />
          </label>
          <p class="helper">
            每人限一张。两个时间都留空时跟随活动售票时间，独立停售时间不得晚于开场。
          </p>
          <label>
            秒杀开始
            <input
              type="datetime-local"
              v-model="form.earlyStart"
              :required="!!form.earlyEnd"
            />
          </label>
          <label>
            秒杀结束
            <input
              type="datetime-local"
              v-model="form.earlyEnd"
              :required="!!form.earlyStart"
            />
          </label>
          <label>
            早鸟价（元）
            <input
              v-model.number="form.earlyPrice"
              type="number"
              min="0"
              max="100000"
              step="0.01"
              required
            />
          </label>
          <label>
            早鸟票库存
            <input
              v-model.number="form.earlyStock"
              type="number"
              min="1"
              max="100000"
              required
            />
          </label>
        </template>
      </div>
      <button
        class="button"
        :disabled="busy"
      >
        {{ busy ? '正在保存…' : '保存草稿' }}
      </button>
    </form>
    <div class="filters">
      <button
        v-for="t in [
          { id: 'events', name: '活动管理' },
          { id: 'offline', name: `已下架 (${archived.length})` },
          { id: 'orders', name: '订单查询' },
          { id: 'checkin', name: '到场核销' },
        ]"
        :key="t.id"
        :class="{ active: tab === t.id }"
        :disabled="busy"
        @click="selectTab(t.id)"
      >
        {{ t.name }}
      </button>
    </div>
    <div
      v-if="tab === 'events' || tab === 'offline'"
      class="table-wrap panel"
    >
      <table>
        <thead>
          <tr>
            <th>活动</th>
            <th>开始时间</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="event in visibleEvents"
            :key="event.id"
          >
            <td>
              <MediaImage
                v-if="event.poster"
                :path="event.poster"
                :private-image="event.status !== 'PUBLISHED'"
                style="
                  width: 56px;
                  height: 65px;
                  object-fit: cover;
                  float: left;
                  margin-right: 12px;
                  border-radius: 7px;
                "
                alt="活动海报"
              />
              <b>{{ event.title }}</b>
              <small>{{ event.venue }}</small>
            </td>
            <td>{{ date(event.starts_at) }}</td>
            <td>
              <span
                class="status"
                :class="event.status"
              >
                {{ statusName[event.status] }}
              </span>
            </td>
            <td>
              <button
                class="outline"
                v-if="event.status !== 'OFFLINE'"
                :disabled="busy || !canEdit(event)"
                :title="canEdit(event) ? '编辑活动信息' : '已结束活动请复制为新草稿'"
                @click="openEdit(event.id)"
              >
                编辑
              </button>
              <button
                v-if="canCopy(event)"
                class="outline"
                :disabled="busy"
                @click="openCopy(event.id)"
              >
                复制为新草稿
              </button>
              <button
                v-if="event.status === 'DRAFT'"
                class="outline"
                :disabled="busy"
                @click="publish(event.id)"
              >
                发布
              </button>
              <RouterLink
                v-else
                :to="`/events/${event.id}`"
                class="text-button"
              >
                查看 ↗
              </RouterLink>
              <button
                v-if="event.status === 'PUBLISHED' || event.status === 'OFFLINE'"
                class="outline"
                :disabled="busy"
                @click="changeVisibility(event)"
              >
                {{ event.status === 'OFFLINE' ? '重新上架' : '下架' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <p
        v-if="!visibleEvents.length"
        class="empty"
      >
        {{ tab === 'offline' ? '还没有下架的活动。' : '暂无在架活动或草稿，可创建新活动。' }}
      </p>
    </div>
    <div
      v-if="tab === 'orders'"
      class="table-wrap panel"
    >
      <p class="helper table-note">展示最近 100 笔订单</p>
      <table>
        <thead>
          <tr>
            <th>活动 / 订单编号</th>
            <th>用户</th>
            <th>票种</th>
            <th>金额</th>
            <th>状态</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="order in orders"
            :key="order.id"
          >
            <td>
              {{ order.event_title }}
              <small>{{ order.id }}</small>
            </td>
            <td>{{ order.buyer_name }}</td>
            <td>
              {{ order.sale_mode === 'SECKILL' ? '【秒杀】' : '' }}{{ order.ticket_name }} ×
              {{ order.quantity }}
            </td>
            <td>¥{{ money(order.amount_cents) }}</td>
            <td>{{ statusName[order.status] }}</td>
          </tr>
        </tbody>
      </table>
      <p
        v-if="!orders.length"
        class="empty"
      >
        还没有订单。
      </p>
    </div>
    <form
      v-if="tab === 'checkin'"
      class="panel checkin-form"
      @submit.prevent="checkIn"
    >
      <p class="eyebrow">欢迎来到现场</p>
      <h2>核销电子票</h2>
      <p class="muted">粘贴用户票夹中的票码。可核销时间为开场前两小时至活动结束前。</p>
      <label>
        电子票码
        <input
          v-model="code"
          required
          maxlength="64"
          placeholder="输入或粘贴 32 位票码"
        />
      </label>
      <button
        class="button"
        :disabled="busy"
      >
        {{ busy ? '正在核销…' : '确认核销 ↗' }}
      </button>
    </form>
  </section>
</template>
