<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { getEditableEvent, updateEvent } from '@/api/organizer'
import type { EventScheduleRequest, UpdateEventRequest } from '@/types/event'
import EventScheduleFields from '@/components/EventScheduleFields.vue'
import { scheduleError, shanghaiDateTimeInput } from '@/utils/eventSchedule'

import ImageUpload from './ImageUpload.vue'
const currentPoster = ref<string>()
const props = defineProps<{ eventId: number }>()
const emit = defineEmits<{ saved: []; cancel: []; savingChange: [value: boolean] }>()
const loading = ref(true)
const loaded = ref(false)
const saving = ref(false)
const error = ref('')
const scheduleEditable = ref(false)
const scheduleReason = ref('')
const schedule = ref<EventScheduleRequest>({
  startsAt: '',
  endsAt: '',
  saleStartsAt: '',
  saleEndsAt: '',
})
const earlyWindow = ref<{ start: string; end: string }>()
let originalEarly = ''
let originalSchedule = ''
const form = reactive<UpdateEventRequest>({ title: '', venue: '', address: '', description: '' })

/** 从编辑专用接口加载最新内容，不使用列表中的旧数据或公共详情缓存。 */
async function load() {
  loading.value = true
  error.value = ''
  try {
    const event = await getEditableEvent(props.eventId)
    currentPoster.value = event.poster
    form.title = event.title
    form.venue = event.venue
    form.address = event.address
    form.description = event.description
    const early = event.tickets.find((t) => t.early_bird)
    earlyWindow.value = early
      ? {
          start: shanghaiDateTimeInput(early.sale_starts_at || event.sale_starts_at),
          end: shanghaiDateTimeInput(early.sale_ends_at || event.sale_ends_at),
        }
      : undefined
    originalEarly = JSON.stringify(earlyWindow.value)
    scheduleEditable.value = event.schedule_editable
    scheduleReason.value = event.schedule_edit_reason
    schedule.value = {
      startsAt: shanghaiDateTimeInput(event.starts_at),
      endsAt: shanghaiDateTimeInput(event.ends_at),
      saleStartsAt: shanghaiDateTimeInput(event.sale_starts_at),
      saleEndsAt: shanghaiDateTimeInput(event.sale_ends_at),
    }
    // 只有用户实际修改了时间才提交，避免日期精度转换影响介绍编辑。
    originalSchedule = JSON.stringify(schedule.value)
    loaded.value = true
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    loading.value = false
  }
}

/** 只提交白名单字段；失败保留输入，成功后通知工作台刷新列表。 */
async function save() {
  if (!loaded.value || saving.value) return
  error.value = ''
  const data: UpdateEventRequest = {
    title: form.title.trim(),
    venue: form.venue.trim(),
    address: form.address.trim(),
    description: form.description.trim(),
  }
  if (Object.values(data).some((value) => !value)) {
    error.value = '请完整填写活动名称、场馆、详细地址和活动介绍'
    return
  }
  if (scheduleEditable.value && JSON.stringify(schedule.value) !== originalSchedule) {
    const message = scheduleError(schedule.value)
    if (message) {
      error.value = message
      return
    }
    Object.assign(data, schedule.value)
  }
  if (
    scheduleEditable.value &&
    earlyWindow.value &&
    JSON.stringify(earlyWindow.value) !== originalEarly
  ) {
    data.earlyStartsAt = earlyWindow.value.start
    data.earlyEndsAt = earlyWindow.value.end
  }
  saving.value = true
  emit('savingChange', true)
  try {
    await updateEvent(props.eventId, { ...data, posterId: form.posterId })
    emit('saved')
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    saving.value = false
    emit('savingChange', false)
  }
}

onMounted(load)
</script>

<template>
  <section
    class="panel event-form"
    aria-labelledby="edit-event-heading"
  >
    <h2 id="edit-event-heading">编辑活动介绍</h2>
    <p class="helper">
      可修改名称、介绍、场馆和地址；已有待支付或已支付订单时不能变更场馆和地址。时间修改规则见下方。
    </p>
    <p
      v-if="error"
      class="message error"
      role="alert"
    >
      {{ error }}
    </p>
    <p
      v-if="loading"
      role="status"
    >
      正在加载活动信息…
    </p>
    <form
      v-else-if="loaded"
      @submit.prevent="save"
    >
      <ImageUpload
        kind="poster"
        :current="currentPoster"
        v-model="form.posterId"
      />
      <div class="form-grid">
        <label class="span-two">
          活动名称
          <input
            v-model="form.title"
            required
            maxlength="100"
            :disabled="saving"
          />
        </label>
        <label class="span-two">
          场馆
          <input
            v-model="form.venue"
            required
            maxlength="100"
            :disabled="saving"
          />
        </label>
        <label class="span-two">
          详细地址
          <input
            v-model="form.address"
            required
            maxlength="200"
            :disabled="saving"
          />
        </label>
        <label class="span-two">
          活动介绍
          <textarea
            v-model="form.description"
            required
            maxlength="4000"
            rows="5"
            :disabled="saving"
          ></textarea>
        </label>
        <p class="helper span-two">{{ scheduleReason }}</p>
        <template v-if="earlyWindow">
          <label>
            秒杀开始
            <input
              required
              type="datetime-local"
              step="1"
              v-model="earlyWindow.start"
              :disabled="saving || !scheduleEditable"
            />
          </label>
          <label>
            秒杀结束
            <input
              required
              type="datetime-local"
              step="1"
              v-model="earlyWindow.end"
              :disabled="saving || !scheduleEditable"
            />
          </label>
          <p class="helper span-two">
            未独立设置的秒杀时间跟随活动售票时间。修改这两个字段后独立生效。
          </p>
        </template>
        <EventScheduleFields
          v-model="schedule"
          :disabled="saving || !scheduleEditable"
        />
      </div>
      <div class="button-row">
        <button
          class="button"
          :disabled="saving"
        >
          {{ saving ? '正在保存…' : '保存修改' }}
        </button>
        <button
          type="button"
          class="outline"
          :disabled="saving"
          @click="emit('cancel')"
        >
          取消编辑
        </button>
      </div>
    </form>
    <div
      v-else
      class="button-row"
    >
      <button
        class="outline"
        @click="load"
      >
        重新加载
      </button>
      <button
        class="outline"
        @click="emit('cancel')"
      >
        取消编辑
      </button>
    </div>
    <button
      v-if="loading"
      class="outline"
      @click="emit('cancel')"
    >
      取消编辑
    </button>
  </section>
</template>
