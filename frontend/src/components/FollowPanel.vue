<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useUserStore } from '@/stores/modules/user'
import type { Profile } from '@/api/profile'
import {
  changeFollow,
  getFollowStatus,
  getFans,
  getFollowing,
  getCommon,
  type FollowCard,
  type FollowStatus,
} from '@/api/follow'
import UserAvatar from './UserAvatar.vue'

const { profile } = defineProps<{ profile: Profile }>()
const store = useUserStore()
const organizer = profile.role === 'ORGANIZER'
const own = store.user?.id === profile.id
const visible = organizer || store.user?.role === 'USER'
const status = ref<FollowStatus>()
const cards = ref<FollowCard[]>([])
const busy = ref(false)
const error = ref('')
const more = ref(false)
const showList = computed(() => !organizer || own || status.value?.following)
const title = organizer ? '粉丝' : own ? '我关注的主办方' : '共同关注的主办方'

// 粉丝按用户 ID 倒序。下一页只取比末条 ID 更小的用户。
async function nextPage() {
  const before = cards.value.at(-1)?.id ?? 0
  const page = await getFans(profile.id, before)
  cards.value.push(...page)
  more.value = page.length === 20
}

async function refresh() {
  cards.value = []
  more.value = false
  if (organizer) {
    status.value = await getFollowStatus(profile.id)
    if (showList.value) await nextPage()
  } else {
    cards.value = own ? await getFollowing() : await getCommon(profile.id)
  }
}

// 写入后重新读服务端状态，失败时提供刷新入口，避免重复点击反转状态。
async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}

function toggle() {
  const enabled = !status.value?.following
  run(async () => {
    await changeFollow(profile.id, enabled)
    await refresh()
  })
}

onMounted(() => {
  if (visible && store.user) run(refresh)
})
</script>

<template>
  <section
    v-if="visible"
    class="panel social"
  >
    <RouterLink
      v-if="!store.user"
      class="outline"
      :to="{ path: '/login', query: { redirect: $route.fullPath } }"
    >
      登录后关注主办方
    </RouterLink>
    <template v-else>
      <header>
        <h2>{{ title }} · {{ organizer ? (status?.fans ?? '…') : cards.length }}</h2>
        <button
          v-if="organizer && !store.isOrganizer && status && !error"
          :class="status.following ? 'outline' : 'button'"
          :disabled="busy"
          @click="toggle"
        >
          {{ status.following ? '取消关注' : '＋ 关注主办方' }}
        </button>
      </header>
      <p
        v-if="organizer && !store.isOrganizer"
        class="muted"
      >
        关注后，主办方和其他粉丝可从这里访问你的公开主页，查看与你共同关注的主办方。
      </p>
      <p
        v-if="error"
        role="alert"
        class="message error"
      >
        {{ error }}
        <button
          class="outline"
          @click="run(refresh)"
        >
          重新加载
        </button>
      </p>
      <template v-else-if="showList">
        <div class="people">
          <RouterLink
            v-for="card in cards"
            :key="card.id"
            :to="'/profiles/' + card.id"
          >
            <UserAvatar
              :nickname="card.nickname"
              :role="card.role"
              :avatar="card.avatar"
            />
            <span>{{ card.nickname }}{{ card.id === store.user.id ? '（我）' : '' }}</span>
            ↗
          </RouterLink>
        </div>
        <p
          v-if="!cards.length && !busy"
          class="muted"
        >
          {{
            organizer
              ? '还没有粉丝。'
              : own
                ? '从活动详情进入主办方主页，关注喜欢的主办方。'
                : '你们暂时没有共同关注。'
          }}
        </p>
        <button
          v-if="more"
          class="outline"
          :disabled="busy"
          @click="run(nextPage)"
        >
          加载更多粉丝
        </button>
      </template>
      <p
        v-if="busy"
        role="status"
      >
        正在加载…
      </p>
    </template>
  </section>
</template>

<style scoped>
.social {
  margin-top: 24px;
  padding: clamp(18px, 4vw, 36px);
}
header,
.people a {
  display: flex;
  align-items: center;
  gap: 12px;
  justify-content: space-between;
}
header {
  flex-wrap: wrap;
}
h2 {
  margin: 0;
  font-size: 21px;
}
.people {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 220px), 1fr));
  gap: 12px;
}
.people:not(:empty) {
  margin: 18px 0;
}
.people a {
  border: 1px solid #dedfd6;
  padding: 14px;
  border-radius: 14px;
}
.people a:hover {
  background: #eff4e7;
}
.people span {
  flex: 1;
  overflow-wrap: anywhere;
}
</style>
