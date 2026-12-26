<script setup lang="ts">
import { ref } from 'vue'
import { uploadImage } from '@/api/profile'
import MediaImage from './MediaImage.vue'
const props = defineProps<{ kind: 'avatar' | 'cover' | 'poster'; current?: string | null }>()
const id = defineModel<string>()
const busy = ref(false),
  error = ref('')
const limit = props.kind === 'avatar' ? 2 : 5
async function choose(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  input.value = ''
  error.value = ''
  busy.value = true
  input.setCustomValidity('请等待图片上传完成')
  try {
    if (file.size > limit * 1024 * 1024) throw Error('请将图片压缩到 ' + limit + ' MB 以内')
    id.value = await uploadImage(file, props.kind)
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
    input.setCustomValidity('')
  }
}
</script>
<template>
  <div class="upload">
    <MediaImage
      v-if="id || current?.startsWith('/api/files/')"
      :path="id ? '/api/files/' + id : current!"
      :private-image="!!id || kind === 'poster'"
      :class="{ round: kind === 'avatar' }"
      alt="图片预览"
    />
    <div>
      <label>
        {{ { avatar: '头像', cover: '主页背景', poster: '活动海报' }[kind] }} · JPG / PNG ·
        {{ limit }} MB 以内
        <input
          type="file"
          accept="image/jpeg,image/png"
          @click="busy && $event.preventDefault()"
          @change="choose"
        />
      </label>
      <small v-if="busy">上传中…</small>
      <button
        v-if="id"
        type="button"
        class="text-button"
        @click="id = undefined"
      >
        撤销本次上传
      </button>
      <p
        v-if="error"
        class="message error"
        role="alert"
      >
        {{ error }}
      </p>
    </div>
  </div>
</template>
<style scoped>
.upload {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 18px;
  padding: 16px 0;
}
.upload div {
  min-width: 0;
  flex: 1 1 210px;
}
.upload img {
  width: 104px;
  height: 80px;
  object-fit: cover;
  border-radius: 12px;
}
.upload img.round {
  width: 80px;
  border-radius: 50%;
}
.upload input {
  display: block;
  width: 100%;
  padding: 6px 0;
  background: none;
  border: 0;
  font-size: 13px;
}
input::file-selector-button {
  border: none;
  padding: 9px 14px;
  border-radius: 20px;
  margin-right: 10px;
  cursor: pointer;
}
</style>
