<script setup lang="ts">
defineProps<{ theme: string; category: string; title: string }>()
</script>
<template>
  <div
    class="poster"
    :class="theme"
    aria-hidden="true"
  >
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
  </div>
</template>
