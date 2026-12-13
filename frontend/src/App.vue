<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useUserStore } from '@/stores/modules/user'
import UserAvatar from '@/components/UserAvatar.vue'

const router = useRouter()
const userStore = useUserStore()

async function logout() {
  try {
    await userStore.signOut()
  } catch {
    // The store clears the local session even if the server is unreachable.
  }
  await router.push('/')
}
</script>
<template>
  <header class="site-header">
    <div class="header-inner">
      <RouterLink
        :to="userStore.isOrganizer ? '/studio' : '/'"
        class="brand"
      >
        赴场
        <span>FUCHANG</span>
      </RouterLink>
      <nav>
        <RouterLink to="/">{{ userStore.isOrganizer ? '活动预览' : '发现现场' }}</RouterLink>
        <RouterLink
          v-if="userStore.user?.role === 'USER'"
          to="/orders"
        >
          我的票夹
        </RouterLink>
        <RouterLink
          v-if="userStore.user?.role === 'ORGANIZER'"
          to="/studio"
        >
          主办方工作台
        </RouterLink>
      </nav>
      <div class="account">
        <template v-if="userStore.user">
          <div class="account-profile">
            <UserAvatar
              :nickname="userStore.user.nickname"
              :role="userStore.user.role"
              :avatar="userStore.user.avatar"
            />
            <div class="profile-text">
              <span class="profile-name">{{ userStore.user.nickname }}</span>
              <span class="profile-role">{{ userStore.isOrganizer ? '主办方' : '用户' }}</span>
            </div>
          </div>
          <button
            class="text-button"
            @click="logout"
          >
            退出
          </button>
        </template>
        <RouterLink
          v-else
          class="button small"
          to="/login"
        >
          登录 / 注册 ↗
        </RouterLink>
      </div>
    </div>
  </header>
  <main><RouterView :key="$route.fullPath" /></main>
  <footer>
    <RouterLink
      to="/"
      class="footer-brand"
    >
      赴场
    </RouterLink>
    <span>把下一个周末，留给现场。</span>
    <span>本地演示 · 支付使用模拟渠道</span>
  </footer>
</template>
