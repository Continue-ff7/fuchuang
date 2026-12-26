<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/stores/modules/user'
import { getProfile, saveProfile, type Profile } from '@/api/profile'
import UserAvatar from '@/components/UserAvatar.vue'
import ImageUpload from '@/components/ImageUpload.vue'
import MediaImage from '@/components/MediaImage.vue'
import FollowPanel from '@/components/FollowPanel.vue'
import Poster from '@/components/Poster.vue'
import { date } from '@/utils/format'

const store = useUserStore(),
  route = useRoute()
const editing = route.name === 'me'
const id = editing ? store.user!.id : Number(route.params.id)
const profile = ref<Profile>(),
  busy = ref(false),
  error = ref(''),
  success = ref(false)
const form = reactive({
  nickname: '',
  city: '',
  bio: '',
  avatarId: undefined as string | undefined,
  coverId: undefined as string | undefined,
})

async function load() {
  const data = await getProfile(id)
  profile.value = data
  Object.assign(form, {
    nickname: data.nickname,
    city: data.city,
    bio: data.bio,
    avatarId: undefined,
    coverId: undefined,
  })
}
onMounted(async () => {
  try {
    await load()
  } catch (e) {
    error.value = (e as Error).message
  }
})
async function save() {
  busy.value = true
  error.value = ''
  success.value = false
  const token = store.token
  try {
    const user = await saveProfile(form)
    if (token !== store.token) return
    store.applySession({ token, user })
    form.avatarId = form.coverId = undefined
    await load()
    success.value = true
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <section class="page-width inner-page">
    <p
      v-if="error"
      class="message error"
      role="alert"
    >
      {{ error }}
    </p>
    <template v-if="profile">
      <article class="identity panel">
        <div class="banner">
          <MediaImage
            v-if="profile.cover"
            :path="profile.cover"
            alt="主页背景"
          />
          <span v-else>赴场 / {{ profile.role === 'ORGANIZER' ? '主办方' : '个人主页' }}</span>
        </div>
        <div class="intro">
          <UserAvatar
            :role="profile.role"
            :nickname="profile.nickname"
            :avatar="profile.avatar"
            style="--avatar-size: 88px"
          />
          <div class="name">
            <p class="eyebrow">
              {{ profile.role === 'ORGANIZER' ? '主办方' : '用户' }} {{ profile.city }}
            </p>
            <h1>{{ profile.nickname }}</h1>
            <p>{{ profile.bio || '还没有填写简介。' }}</p>
          </div>
          <RouterLink
            v-if="editing"
            class="outline"
            :to="'/profiles/' + id"
          >
            查看公开主页 ↗
          </RouterLink>
          <RouterLink
            v-else-if="store.user?.id === id"
            class="outline"
            to="/me"
          >
            编辑资料
          </RouterLink>
        </div>
      </article>
      <RouterLink
        v-if="store.user?.id === id && profile.role === 'USER'"
        class="outline"
        to="/points"
      >
        每日签到 · 我的积分 →
      </RouterLink>
      <FollowPanel
        :key="store.user?.id"
        :profile="profile"
      />
      <form
        v-if="editing"
        @submit.prevent="save"
        class="panel edit"
        @input="success = false"
      >
        <h2>编辑公开资料</h2>
        <p class="muted">保存后，访客可看到以下资料。请勿上传证件或填写私人联系方式。</p>
        <fieldset :disabled="busy">
          <ImageUpload
            kind="avatar"
            :current="profile.avatar"
            v-model="form.avatarId"
          />
          <ImageUpload
            v-if="store.isOrganizer"
            kind="cover"
            :current="profile.cover"
            v-model="form.coverId"
          />
          <div class="form-grid">
            <label>
              {{ store.isOrganizer ? '主办方名称' : '昵称' }}
              <input
                v-model.trim="form.nickname"
                required
                maxlength="30"
              />
            </label>
            <label>
              城市
              <input
                v-model.trim="form.city"
                maxlength="30"
              />
            </label>
            <label class="span-two">
              简介
              <textarea
                v-model="form.bio"
                maxlength="500"
                rows="4"
              />
            </label>
          </div>
        </fieldset>
        <p
          v-if="success"
          class="message success"
          role="status"
        >
          资料已保存
        </p>
        <button
          class="button"
          :disabled="busy"
        >
          {{ busy ? '保存中…' : '保存资料' }}
        </button>
        <RouterLink
          v-if="store.isOrganizer"
          class="text-button"
          to="/studio"
        >
          返回主办方工作台 ↗
        </RouterLink>
      </form>
      <section
        v-if="profile.role === 'ORGANIZER'"
        class="shows"
      >
        <h2>已发布活动 · {{ profile.events.length }}</h2>
        <p
          v-if="!profile.events.length"
          class="muted"
        >
          还没有公开活动。
        </p>
        <div class="cards">
          <RouterLink
            v-for="item in profile.events"
            :key="item.id"
            class="event-card"
            :to="'/events/' + item.id"
          >
            <Poster
              :theme="item.theme"
              :title="item.title"
              :category="item.category"
              :path="item.poster"
            />
            <h3>{{ item.title }}</h3>
            <small>{{ date(item.starts_at) }} · {{ item.venue }}</small>
          </RouterLink>
        </div>
      </section>
    </template>
  </section>
</template>
<style scoped>
.identity {
  padding: 0;
  overflow: hidden;
}
.banner {
  background: linear-gradient(125deg, #20251d, #43523e);
  height: clamp(120px, 18vw, 260px);
  display: grid;
  grid-template-rows: minmax(0, 1fr);
  place-items: center;
  color: var(--accent);
  letter-spacing: 0.16em;
  font-weight: 700;
  overflow: hidden;
}
.banner img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  min-height: 0;
}
.intro {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 22px;
  padding: clamp(20px, 4vw, 44px);
}
.name {
  flex: 1 1 250px;
  overflow-wrap: anywhere;
}
.name h1 {
  font-size: 32px;
  margin: 0;
}
.name p {
  white-space: pre-wrap;
}
.edit {
  padding: clamp(18px, 4vw, 40px);
}
.edit,
.shows {
  margin-top: 28px;
}
fieldset {
  border: 0;
  padding: 0;
  margin: 0 0 22px;
  min-width: 0;
}
.edit .text-button {
  margin-left: 16px;
}
.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 260px), 1fr));
  gap: 24px;
}
</style>
