<script setup lang="ts">
import MediaImage from './MediaImage.vue'
defineProps<{ path?: string; draft?: boolean; theme: string; category: string; title: string }>()
</script>
<template>
  <div
    class="poster"
    :class="theme"
    aria-hidden="true"
  >
    <MediaImage
      v-if="path"
      :path="path"
      :private-image="draft"
      class="actual-poster"
      alt="活动海报"
    />
    <template v-else>
      <div class="poster-orbit"></div>
      <div class="poster-orbit second"></div>
      <div class="poster-orbit third"></div>
      <span class="poster-top">
        赴场 PRESENTS
        <span>LIVE / {{ category }}</span>
      </span>
      <strong>{{ title.split(' · ')[0] }}</strong>
      <span class="poster-bottom">
        LET'S MEET
        <br />
        IN REAL LIFE. ↗
      </span>
    </template>
  </div>
</template>
<style scoped>
.poster:has(.actual-poster) {
  position: relative;
}
.actual-poster {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  z-index: 2;
}
</style>
