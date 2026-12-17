<template>
  <div class="dash">
    <section class="welcome">
      <p class="hello">{{ greeting }}，{{ user.displayName }}</p>
      <p class="desc">{{ [user.userInfo?.stationName, ...user.roleLabels].filter(Boolean).join(' · ') }}</p>
    </section>
    <div class="entries">
      <router-link v-for="entry in entries" :key="entry.path" class="entry" :to="entry.path">
        <span class="kicker">{{ entry.group }}</span>
        <strong>{{ entry.title }} →</strong>
      </router-link>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useUserStore } from '@/stores/user'

import { navigation } from '@/utils/access'
const user = useUserStore()
const entries = computed(() => navigation(user.userInfo).flatMap(g =>
  g.links.filter(link => !['送货单', '分给厨房', '日成本'].includes(link.title)).map(l => ({ ...l, group: g.title }))))
const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 11) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})
</script>

<style scoped>
.dash {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.welcome,
.entry {
  background: #fff;
  border: 1px solid #dde4eb;
  border-radius: 12px;
}
.welcome {
  padding: 28px 28px 24px;
}
.hello {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
  color: #1d2b3a;
}
.desc {
  margin: 10px 0 0;
  color: #516579;
  line-height: 1.7;
}
.entries {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}
.entry {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 22px 24px 20px;
  text-decoration: none;
  color: inherit;
  transition: border-color 0.15s ease, transform 0.15s ease;
}
.entry:hover {
  border-color: #243e58;
  transform: translateY(-1px);
}
.kicker {
  color: #243e58;
  font-size: 12px;
  letter-spacing: 1px;
}
.entry strong {
  font-size: 18px;
  color: #1d2b3a;
}
.entry span:last-child {
  color: #516579;
  line-height: 1.6;
}
@media (max-width: 980px) {
  .entries {
    grid-template-columns: 1fr;
  }
}
</style>
