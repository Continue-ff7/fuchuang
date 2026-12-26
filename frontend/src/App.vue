<script setup lang="ts">
import { watch } from 'vue'
import { useFeedStore } from '@/stores/modules/feed'
import { useRouter } from 'vue-router'
import { useUserStore } from '@/stores/modules/user'
import UserAvatar from '@/components/UserAvatar.vue'

const router = useRouter()
const userStore = useUserStore()
const notices = useFeedStore()
watch(
  () => (userStore.initialized && userStore.user?.role === 'USER' ? userStore.token : ''),
  (token, _, onCleanup) => {
    if (token) onCleanup(notices.connect(token))
    else if (userStore.initialized && !userStore.token && router.currentRoute.value.meta.auth)
      void router.replace({
        name: 'login',
        query: { redirect: router.currentRoute.value.fullPath },
      })
  },
  { immediate: true },
)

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
          to="/feed"
        >
          关注动态
          <span
            class="unread-dot"
            v-if="notices.unread"
            aria-live="polite"
          >
            {{ notices.unread > 99 ? '99+' : notices.unread }}
          </span>
        </RouterLink>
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
          <RouterLink
            to="/me"
            class="account-profile"
            aria-label="个人中心"
          >
            <UserAvatar
              :nickname="userStore.user.nickname"
              :role="userStore.user.role"
              :avatar="userStore.user.avatar"
            />
            <div class="profile-text">
              <span class="profile-name">{{ userStore.user.nickname }}</span>
              <span class="profile-role">{{ userStore.isOrganizer ? '主办方' : '用户' }}</span>
            </div>
          </RouterLink>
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
  <RouterLink
    v-if="notices.toast && $route.name !== 'feed'"
    class="feed-toast"
    to="/feed"
    @click="notices.toast = false"
  >
    关注的主办方有新动态 · 查看 ↗
  </RouterLink>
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
<style scoped>
.unread-dot {
  position: absolute;
  top: -3px;
  right: -13px;
  border-radius: 20px;
  padding: 2px 5px;
  font-size: 10px;
  line-height: 1.2;
  background: #b73325;
  color: white;
}
.feed-toast {
  position: fixed;
  z-index: 20;
  right: 20px;
  bottom: 24px;
  padding: 16px 20px;
  background: var(--ink);
  color: white;
  border-radius: 14px;
  box-shadow: 0 8px 28px #0002;
}
</style>
