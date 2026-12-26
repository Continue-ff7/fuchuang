<script setup lang="ts">
import type { EventScheduleRequest } from '@/types/event'

const schedule = defineModel<EventScheduleRequest>({ required: true })
defineProps<{ disabled?: boolean }>()
</script>

<template>
  <label>
    活动开始（北京时间）
    <input
      v-model="schedule.startsAt"
      type="datetime-local"
      step="1"
      required
      :disabled="disabled"
    />
  </label>
  <label>
    活动结束（北京时间）
    <input
      v-model="schedule.endsAt"
      type="datetime-local"
      step="1"
      required
      :disabled="disabled"
    />
  </label>
  <label>
    开售时间（北京时间）
    <input
      v-model="schedule.saleStartsAt"
      type="datetime-local"
      step="1"
      required
      :disabled="disabled"
    />
  </label>
  <label>
    停售时间（北京时间）
    <input
      v-model="schedule.saleEndsAt"
      type="datetime-local"
      step="1"
      required
      :disabled="disabled"
    />
  </label>
</template>
