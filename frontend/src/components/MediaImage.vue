<script setup lang="ts">
import { ref, watch } from 'vue'
import { useUserStore } from '@/stores/modules/user'
const props = defineProps<{ path: string; privateImage?: boolean }>()
const src = ref('')
const failed = ref(false)
const store = useUserStore()
// img 标签不会自动附带 Bearer。仅向本项目生成的文件路径发送凭据。
watch(
  () => [props.path, props.privateImage, store.token],
  async (_, __, onCleanup) => {
    src.value = ''
    failed.value = false
    if (!props.path.startsWith('/api/files/')) return
    const url = (import.meta.env.VITE_API_BASE_URL || '/api') + props.path.slice(4)
    if (!props.privateImage) {
      src.value = url
      return
    }
    const controller = new AbortController()
    let preview = ''
    onCleanup(() => {
      controller.abort()
      if (preview) URL.revokeObjectURL(preview)
    })
    try {
      const response = await fetch(url, {
        headers: { Authorization: 'Bearer ' + store.token },
        signal: controller.signal,
      })
      if (!response.ok) throw Error()
      const blob = await response.blob()
      if (!controller.signal.aborted) src.value = preview = URL.createObjectURL(blob)
    } catch {
      if (!controller.signal.aborted) failed.value = true
    }
  },
  { immediate: true },
)
</script>
<template>
  <img
    v-if="src && !failed"
    :src="src"
    loading="lazy"
    @error="failed = true"
  />
  <span
    v-else-if="failed"
    class="image-error"
  >
    图片暂不可用
  </span>
</template>
<style scoped>
.image-error {
  font-size: 12px;
  color: #725e54;
}
</style>
