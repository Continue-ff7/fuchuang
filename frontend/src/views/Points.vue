<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getPoints, signToday, type Points } from '@/api/points'

const data = ref<Points>()
const busy = ref(false)
const notice = ref('')
const error = ref('')
// 按服务器业务日期拆分年月日，避免浏览器把日期字符串当成 UTC 时间。
const calendar = computed(() => {
  const [year, month, day] = (data.value?.today || '2000-01-01').split('-').map(Number)
  return {
    year,
    month,
    day,
    blank: (new Date(year, month - 1, 1).getDay() + 6) % 7,
    length: new Date(year, month, 0).getDate(),
  }
})

async function load(action: 'sign' | 'more' | 'refresh' = 'refresh') {
  if (busy.value) return
  busy.value = true
  error.value = notice.value = ''
  try {
    if (action === 'sign') {
      const amount = await signToday()
      notice.value = amount ? '签到成功，获得 ' + amount + ' 积分' : '今天已经签到过了'
    }
    const old = data.value
    const before = action === 'more' ? old?.records.at(-1)?.date : undefined
    const next = await getPoints(before)
    if (before && old) {
      if (old.balance !== next.balance) {
        data.value = await getPoints()
        return
      }
      next.records = old.records.concat(next.records)
    }
    data.value = next
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
onMounted(() => load())
</script>

<template>
  <main class="page-width points">
    <RouterLink to="/me">← 个人中心</RouterLink>
    <p
      v-if="notice"
      role="status"
    >
      {{ notice }}
    </p>
    <p
      v-if="error"
      role="alert"
    >
      {{ error }}
      <button @click="load()">刷新</button>
    </p>
    <p v-if="!data && busy">正在读取积分…</p>
    <template v-if="data">
      <section class="hero-points">
        <div>
          我的积分
          <strong>{{ data.balance }}</strong>
          已连续签到 {{ data.streak }} 天
        </div>
        <button
          :disabled="busy || data.days.includes(calendar.day)"
          @click="load('sign')"
        >
          {{ data.days.includes(calendar.day) ? '今日已签到 ✓' : '立即签到' }}
        </button>
      </section>
      <section>
        <h2>{{ calendar.year }} 年 {{ calendar.month }} 月 · 已签 {{ data.days.length }} 天</h2>
        <p>每天 +5 积分，连续每满 7 天额外 +20。按北京时间更新。</p>
        <div class="grid-days">
          <span
            v-for="w in '一二三四五六日'"
            :key="w"
          >
            {{ w }}
          </span>
          <span
            v-for="n in calendar.blank"
            :key="'blank' + n"
          ></span>
          <span
            v-for="n in calendar.length"
            :key="n"
            :class="{ done: data.days.includes(n), today: n === calendar.day }"
          >
            {{ n }}{{ data.days.includes(n) ? '✓' : '' }}
          </span>
        </div>
        <button
          class="outline"
          :disabled="busy"
          @click="load()"
        >
          刷新日历
        </button>
      </section>
      <section>
        <h2>积分明细</h2>
        <p v-if="!data.records.length">还没有积分记录，签到领取第一笔积分吧。</p>
        <div
          v-for="row in data.records"
          :key="row.date"
          class="line"
        >
          <span>
            {{ row.date }} · 签到{{ row.bonus ? '（含连签奖励 +' + row.bonus + '）' : '' }}
          </span>
          <b>+{{ row.points }}</b>
        </div>
        <button
          v-if="data.more"
          class="outline"
          :disabled="busy"
          @click="load('more')"
        >
          查看更早记录
        </button>
      </section>
    </template>
  </main>
</template>

<style scoped>
.points {
  max-width: 740px;
  margin: 32px auto 80px;
}
section {
  background: white;
  border: 1px solid #e7e5de;
  border-radius: 20px;
  padding: clamp(14px, 4vw, 32px);
  margin-top: 18px;
}
.hero-points,
.line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.hero-points {
  background: #173e36;
  color: white;
}
strong {
  display: block;
  font-size: 44px;
}
.hero-points button {
  background: #dcf491;
  color: #183e35;
  border: 0;
  padding: 14px 24px;
  border-radius: 32px;
  font-weight: 700;
}
button:disabled {
  opacity: 0.65;
  cursor: default;
}
.grid-days {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 5px;
  margin: 22px 0;
}
.grid-days span {
  text-align: center;
  line-height: 40px;
  border-radius: 12px;
}
.done {
  background: #e2f5db;
  color: #205b39;
}
.today {
  outline: 2px solid #29654b;
}
.line {
  padding: 16px 0;
  border-top: 1px solid #eee;
}
.line b {
  color: #216b4e;
}
</style>
