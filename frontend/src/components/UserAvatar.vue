<script setup lang="ts">
import { computed, ref, watch } from 'vue'

const props = defineProps<{
  nickname: string
  role: 'USER' | 'ORGANIZER'
  avatar?: string | null
}>()
const initial = computed(() => Array.from(props.nickname.trim())[0] || '赴')
const failed = ref(false)
const imageUrl = computed(() => {
  const value = props.avatar || ''
  if (value.startsWith('/api/files/'))
    return (import.meta.env.VITE_API_BASE_URL || '/api') + value.slice(4)
  return /^(https?:\/\/|\/(?!\/))/.test(value) ? value : ''
})
watch(
  () => props.avatar,
  () => {
    failed.value = false
  },
)
</script>

<template>
  <span
    class="user-avatar"
    :class="{ organizer: role === 'ORGANIZER' }"
    role="img"
    :aria-label="`${nickname}${imageUrl && !failed ? '的头像' : '的默认头像'}`"
    :title="nickname"
  >
    <img
      v-if="imageUrl && !failed"
      :src="imageUrl"
      alt=""
      @error="failed = true"
    />
    <template v-else>{{ initial }}</template>
  </span>
</template>

<style scoped>
.user-avatar {
  width: var(--avatar-size, 36px);
  height: var(--avatar-size, 36px);
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: #e0d7ec;
  color: #524169;
  border: 1px solid #d1c5e0;
  font-size: 16px;
  font-weight: 700;
}

.organizer {
  background: #dfe7cf;
  color: #4d6134;
  border-color: #c6d5b2;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: inherit;
}
</style>
