<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/stores/modules/user'
import { safeRedirect } from '@/utils/navigation'
import { sendLoginCode } from '@/api/auth'

import { joinOrganizer } from '@/api/profile'
const joining = ref(false),
  city = ref(''),
  bio = ref('')
const mode = ref<'password' | 'sms' | 'register'>('password')
const register = computed(() => mode.value === 'register')
const phone = ref('')
const password = ref('')
const nickname = ref('')
const error = ref('')
const busy = ref(false)
const code = ref('')
const sending = ref(false)
const hint = ref('')
const now = ref(Date.now())
const cooldowns = ref<Record<string, number>>({})
const remaining = computed(() =>
  Math.max(0, Math.ceil(((cooldowns.value[phone.value] || 0) - now.value) / 1000)),
)
let timer: ReturnType<typeof setInterval> | undefined
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

function startJoin() {
  joining.value = true
  switchMode('register')
}

function toggleMode() {
  joining.value = false
  switchMode(register.value ? 'password' : 'register')
}

function switchMode(value: 'password' | 'sms' | 'register') {
  mode.value = value
  code.value = ''
  password.value = ''
  error.value = ''
  hint.value = ''
}

async function sendCode() {
  if (!/^1[3-9]\d{9}$/.test(phone.value)) {
    error.value = '请输入有效的手机号'
    return
  }
  sending.value = true
  error.value = ''
  hint.value = ''
  try {
    const result = await sendLoginCode(phone.value)
    now.value = Date.now()
    cooldowns.value[phone.value] = now.value + result.retryAfterSeconds * 1000
    hint.value = result.message
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    sending.value = false
  }
}

onMounted(() => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})
onUnmounted(() => clearInterval(timer))

async function submit() {
  busy.value = true
  error.value = ''
  try {
    const credentials = { phone: phone.value, password: password.value }
    if (joining.value) {
      userStore.applySession(
        await joinOrganizer(
          { ...credentials, nickname: nickname.value },
          code.value,
          city.value,
          bio.value,
        ),
      )
      await router.push('/me')
      return
    }
    if (mode.value === 'sms') {
      await userStore.signInBySms({ phone: phone.value, code: code.value })
    } else if (register.value) {
      await userStore.signUp({ ...credentials, nickname: nickname.value })
    } else {
      await userStore.signIn(credentials)
    }
    const home = userStore.isOrganizer ? '/studio' : '/'
    await router.push(safeRedirect(route.query.redirect, home))
  } catch (cause) {
    error.value = (cause as Error).message
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="login-layout page-width">
    <div class="login-intro">
      <p class="eyebrow">赴一场，喜欢的生活</p>
      <h1>
        下一次相遇，
        <br />
        从这里开始。
      </h1>
      <p class="muted">收藏期待，留住现场。</p>
    </div>
    <form
      class="panel login-form"
      @submit.prevent="submit"
    >
      <h2>{{ joining ? '主办方入驻' : register ? '创建账号' : '欢迎回来' }}</h2>
      <div
        v-if="!register"
        class="login-tabs"
        role="group"
        aria-label="登录方式"
      >
        <button
          type="button"
          :class="{ active: mode === 'password' }"
          :disabled="busy || sending"
          @click="switchMode('password')"
        >
          密码登录
        </button>
        <button
          type="button"
          :class="{ active: mode === 'sms' }"
          :disabled="busy || sending"
          @click="switchMode('sms')"
        >
          短信登录
        </button>
      </div>
      <label>
        手机号
        <input
          v-model="phone"
          required
          pattern="1[3-9][0-9]{9}"
          placeholder="请输入手机号"
          autocomplete="tel"
          :disabled="busy || sending"
        />
      </label>
      <label v-if="register">
        {{ joining ? '主办方名称' : '昵称' }}
        <input
          v-model="nickname"
          required
          maxlength="30"
          autocomplete="nickname"
        />
      </label>
      <label v-if="mode !== 'sms'">
        密码
        <input
          v-model="password"
          type="password"
          required
          :minlength="register ? 8 : 1"
          maxlength="72"
          :autocomplete="register ? 'new-password' : 'current-password'"
          placeholder="请输入密码"
        />
      </label>
      <template v-if="joining">
        <label>
          所在城市
          <input
            v-model.trim="city"
            required
            maxlength="30"
          />
        </label>
        <label>
          主办方简介
          <textarea
            v-model.trim="bio"
            required
            maxlength="500"
            rows="3"
          />
        </label>
        <small>请用未注册手机号入驻。入驻后可在个人中心上传头像及背景图。</small>
      </template>
      <label v-if="mode === 'sms' || joining">
        验证码
        <div class="sms-code-input">
          <input
            v-model="code"
            required
            pattern="[0-9]{6}"
            inputmode="numeric"
            maxlength="6"
            autocomplete="one-time-code"
            placeholder="6 位验证码"
            :disabled="busy"
          />
          <button
            type="button"
            class="outline"
            :disabled="sending || busy || remaining > 0"
            @click="sendCode"
          >
            {{ sending ? '发送中…' : remaining > 0 ? `${remaining} 秒后重发` : '获取验证码' }}
          </button>
        </div>
      </label>
      <p
        v-if="hint"
        class="message success"
        role="status"
      >
        {{ hint }}
      </p>
      <p
        v-if="mode === 'sms'"
        class="helper"
      >
        未注册手机号验证后自动创建普通用户。已有账号将保留原身份。
      </p>
      <p
        v-if="error"
        class="message error"
      >
        {{ error }}
      </p>
      <button
        class="button"
        :disabled="busy || sending"
      >
        {{ busy ? '正在提交…' : joining ? '确认入驻' : register ? '注册并登录' : '登录赴场' }}
      </button>
      <button
        type="button"
        class="text-button"
        :disabled="busy || sending"
        @click="toggleMode"
      >
        {{ register ? '已有账号？去登录' : '第一次来？创建账号' }}
      </button>
      <button
        v-if="!joining"
        type="button"
        class="outline"
        :disabled="busy || sending"
        @click="startJoin"
      >
        我是主办方 · 申请入驻 ↗
      </button>
      <div class="demo-info">
        <b>本地演示账号</b>
        <p>
          用户　13800000002
          <br />
          主办方　13800000001
        </p>
        <p>初始密码　FcDemo123!</p>
        <small>如已修改 DEMO_PASSWORD，请使用配置后的密码。</small>
      </div>
    </form>
  </div>
</template>
