<template>
  <main class="access">
    <div class="card">
      <section class="brand">
        <div class="seal">
          <svg viewBox="0 0 40 40" width="36" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
            <path d="M20 1 39 20 20 39 1 20Z M13 14V26M27 14V26M13 20H27M20 8V32"/>
          </svg>
          酒店管理 · 员工门户
        </div>
        <h1>餐饮物资管理</h1>
        <p>食材申报　/　采购协同　/　库存盘点</p>
        <svg class="lake" viewBox="0 0 520 320" aria-hidden="true">
          <defs>
            <linearGradient id="moon" x2="0" y2="1"><stop stop-color="#ffe8b1"/><stop offset="1" stop-color="#c29559"/></linearGradient>
            <pattern id="windows" width="18" height="22" patternUnits="userSpaceOnUse">
              <path d="M4 19V4H14V19M9 4V19" fill="#e7c481" fill-opacity=".15" stroke="#daba82" stroke-width=".8"/>
            </pattern>
          </defs>
          <circle cx="374" cy="91" r="51" fill="url(#moon)"/>
          <circle v-for="n in 3" :key="n" cx="374" cy="91" :r="56+n*6" stroke="#eed699" opacity=".2" fill="none"/>
          <path fill="#366165" d="M0 107Q32 74 98 111T195 129Q270 84 332 127T520 74V245H0Z"/>
          <path fill="#20474e" d="M0 75Q60 116 120 125T300 157Q331 117 411 143L520 100V240H0Z"/>
          <g stroke="#dbbd86" fill="#16343d" stroke-linejoin="round">
            <path d="M-10 158H396L438 184H-10Z M0 184H418V242H0" />
            <path fill="url(#windows)" d="M0 191H411V238H0Z"/>
            <g v-for="x in [10,298]" :key="x" :transform="'translate('+x+',12)'">
              <path d="M0 230V139L44 110 88 139V230Z M-9 141L44 101 97 141Z"/>
              <path fill="url(#windows)" d="M8 146H80V222H8Z"/>
            </g>
            <path d="M131 242V119H259V242Z M116 120L152 99H238L274 120Z M152 99L195 64 238 99Z M195 64V41L217 47 195 53"/>
            <path d="M132 127H258V199H132Z" fill="url(#windows)"/>
            <path d="M122 203H268L248 189H142Z M150 242V223a10 10 0 0 1 20 0V242 M180 242V222a15 15 0 0 1 30 0V242 M220 242V223a10 10 0 0 1 20 0V242"/>
            <path v-for="x in [442,473,503]" :key="x" :transform="'translate('+x+',0)'" d="M0 242V158M0 117Q-30 205 0 218Q30 205 0 117Z" fill="#153c40"/>
            <path d="M0 242H520M0 248H520M102 253H289M137 259H247M325 258H417M356 264H393" fill="none"/>
          </g>
          <g stroke="#cca978" opacity=".48">
            <path v-for="i in 34" :key="i" :d="'M'+((i*113)%510)+' '+(253+i*1.9)+'h'+(10+i%6*13)"/>
          </g>
        </svg>
      </section>
      <section class="form">
        <h2>{{ copy[mode][0] }}</h2>
        <p class="hint">{{ copy[mode][1] }}</p>
        <form @submit.prevent="submit" :key="mode">
          <label>账号
            <el-input v-model.trim="username" required autocomplete="username" :maxlength="mode === 'register' ? 32 : 64" :placeholder="mode === 'register' ? '3–32 位字母、数字或 . _ -' : '请输入员工账号'" />
          </label>
          <label v-if="mode === 'register'">真实姓名
            <el-input v-model.trim="realName" required autocomplete="name" maxlength="64" placeholder="供管理员核验身份" />
          </label>
          <label v-if="mode === 'reset'">一次性重置码
            <el-input v-model.trim="proof" required autocomplete="one-time-code" placeholder="请输入管理员提供的重置码" />
          </label>
          <label>{{ mode === 'reset' ? '新密码' : '密码' }}
            <el-input v-model="password" required type="password" show-password :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" :placeholder="mode === 'login' ? '请输入密码' : '至少 10 位，最多 72 字节'" />
          </label>
          <label v-if="mode !== 'login'">确认密码
            <el-input v-model="repeat" required type="password" show-password autocomplete="new-password" placeholder="请再次输入密码" />
          </label>
          <div v-else class="row">
            <el-checkbox v-model="remember">记住账号</el-checkbox>
            <button type="button" :disabled="busy" @click="switchTo('reset')">忘记密码？</button>
          </div>
          <el-button class="submit" native-type="submit" type="primary" :loading="busy">{{ copy[mode][2] }}</el-button>
        </form>
        <footer>
          <template v-if="mode === 'login'">还没有账号？ <button :disabled="busy" @click="switchTo('register')">注册账号</button></template>
          <button v-else :disabled="busy" @click="switchTo('login')">← 返回登录</button>
        </footer>
      </section>
    </div>
  </main>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import request from '@/utils/request'

const copy = {
  login: ['欢迎回来', '使用员工账号登录，系统将自动加载您的工作台', '登录工作台'],
  register: ['注册账号', '提交后请联系管理员核验身份，分配角色后即可登录', '提交注册申请'],
  reset: ['重置密码', '请联系管理员核验身份，领取 15 分钟内有效的重置码', '确认重置密码'],
}
type Mode = keyof typeof copy
const mode = ref<Mode>('login')
const user = useUserStore()
const route = useRoute()
const router = useRouter()
const username = ref(localStorage.getItem('hotel.remembered') || '')
const remember = ref(!!username.value)
const password = ref('')
const realName = ref('')
const repeat = ref('')
const proof = ref('')
const busy = ref(false)

function switchTo(next: Mode) {
  if (next === 'register') username.value = ''
  mode.value = next
  password.value = repeat.value = proof.value = realName.value = ''
}

async function submit() {
  if (busy.value) return
  if (!username.value || !password.value) return ElMessage.warning('请填写账号与密码')
  if (mode.value !== 'login') {
    if (password.value.trim().length < 10) return ElMessage.warning('密码至少 10 位')
    if (repeat.value !== password.value) return ElMessage.warning('两次输入的密码不一致')
  }
  busy.value = true
  try {
    if (mode.value === 'login') {
      await user.login(username.value, password.value)
      if (remember.value) localStorage.setItem('hotel.remembered', username.value)
      else localStorage.removeItem('hotel.remembered')
      const path = route.query.redirect
      await router.replace(typeof path === 'string' && /^\/[a-z]/.test(path) ? path : '/dashboard')
    } else {
      const register = mode.value === 'register'
      await request.post('/system/auth/' + mode.value, {
        username: username.value, password: password.value,
        ...(register ? { realName: realName.value } : { proof: proof.value }),
      })
      ElMessage.success(register ? '申请已提交，请等待管理员审核' : '密码已重置，请使用新密码登录')
      switchTo('login')
    }
  } finally {
    busy.value = false
  }
}
</script>

<style scoped>
.access { min-height: 100dvh; display: grid; place-items: center; padding: 32px; box-sizing: border-box; background: radial-gradient(ellipse at 20% 15%,#fffaf1,transparent 55%),#eae9e3; }
.card { width: min(100%,1000px); display: grid; grid-template-columns: 1fr 1fr; background: white; border-radius: 24px; overflow: hidden; box-shadow: 0 28px 76px #1d354522; }
.brand { position: relative; overflow: hidden; color: #fff7e7; padding: 56px 10% 310px; background: linear-gradient(155deg,#112837,#243e58 72%,#1d2b3a); }
.seal { display: flex; align-items: center; gap: 12px; color: #ebcb92; font-size: 14px; letter-spacing: .16em; }
h1 { font-size: clamp(32px,4vw,46px); letter-spacing: .06em; margin: 52px 0 14px; }
.brand p { font-size: 14px; color: #c3d7d6; margin: 0; }
.lake { position: absolute; left: 0; bottom: 0; width: 100%; }
.form { padding: 54px 12%; align-self: center; }
h2 { margin: 0; font-size: 30px; letter-spacing: .04em; }
.hint,footer { color: #64747c; font-size: 14px; line-height: 1.7; }
.hint { margin: 10px 0 30px; }
form > label { display: block; margin: 16px 0 0; font-size: 14px; font-weight: 500; }
label :deep(.el-input) { margin-top: 8px; height: 46px; --el-input-border-radius: 10px; }
.row { display: flex; align-items: center; justify-content: space-between; margin-top: 10px; }
.row :deep(label) { margin: 0; }
button:not(.submit) { border: none; padding: 0; color: #16695e; background: transparent; cursor: pointer; font: inherit; font-size: 14px; }
button:not(.submit):hover { text-decoration: underline; }
.submit { width: 100%; margin-top: 24px; height: 48px; font-size: 16px; border-radius: 10px; box-shadow: 0 8px 18px #16695e24; }
footer { margin-top: 24px; text-align: center; }
@media(max-width:760px) {
  .access { padding: 14px; }
  .card { grid-template-columns: 1fr; max-width: 460px; }
  .brand { padding: 24px; }
  .lake { width: 42%; left: auto; right: -6%; }
  .brand p { display:none; }
  h1 { font-size: 23px; margin: 12px 0 0; }
  .seal { font-size: 11px; gap: 6px; }
  .seal svg { width: 24px; }
  .form { padding: 32px 24px; }
  h2 { font-size: 24px; }
}
</style>
