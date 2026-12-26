<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { copyExpiredEvent, getEditableEvent } from '@/api/organizer'
import type { Event } from '@/types/event'
import EventScheduleFields from '@/components/EventScheduleFields.vue'
import { defaultEventSchedule, scheduleError } from '@/utils/eventSchedule'

const props = defineProps<{ eventId: number }>()
const emit = defineEmits<{ copied: [event: Event]; cancel: []; savingChange: [value: boolean] }>()
const title = ref('')
const sourceTitle = ref('')
const schedule = ref(defaultEventSchedule())
const loading = ref(true)
const loaded = ref(false)
const saving = ref(false)
const error = ref('')

/** 复制表单读取原活动名称，仅提供新时间建议，不直接提交旧时间。 */
async function load() {
  loading.value = true
  error.value = ''
  try {
    const source = await getEditableEvent(props.eventId)
    sourceTitle.value = source.title
    title.value = source.title.slice(0, 94) + '（副本）'
    loaded.value = true
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    loading.value = false
  }
}

/** 每次成功复制产生独立草稿，需主办方另行发布。 */
async function copy() {
  if (!loaded.value || saving.value) return
  error.value = title.value.trim() ? scheduleError(schedule.value) : '请填写新活动名称'
  if (error.value) return
  saving.value = true
  emit('savingChange', true)
  try {
    const draft = await copyExpiredEvent(props.eventId, {
      title: title.value.trim(),
      ...schedule.value,
    })
    emit('copied', draft)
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
    aria-labelledby="copy-event-heading"
  >
    <h2 id="copy-event-heading">复制为新草稿</h2>
    <p class="helper">
      沿用原活动的介绍、场馆、票种、票价和限购，总库存重新作为新活动余票。不会复制订单、电子票或核销记录。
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
      正在加载原活动…
    </p>
    <form
      v-else-if="loaded"
      @submit.prevent="copy"
    >
      <p class="helper">原活动：{{ sourceTitle }}。请确认新活动名称及时间，保存后仍需发布。</p>
      <div class="form-grid">
        <label class="span-two">
          新活动名称
          <input
            v-model="title"
            required
            maxlength="100"
            :disabled="saving"
          />
        </label>
        <EventScheduleFields
          v-model="schedule"
          :disabled="saving"
        />
      </div>
      <div class="button-row">
        <button
          class="button"
          :disabled="saving"
        >
          {{ saving ? '正在复制…' : '创建新草稿' }}
        </button>
        <button
          type="button"
          class="outline"
          :disabled="saving"
          @click="emit('cancel')"
        >
          取消复制
        </button>
      </div>
    </form>
    <div
      v-else-if="!loading"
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
        取消复制
      </button>
    </div>
    <button
      v-if="loading"
      class="outline"
      @click="emit('cancel')"
    >
      取消复制
    </button>
  </section>
</template>
