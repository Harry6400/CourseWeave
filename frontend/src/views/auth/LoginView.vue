<script setup lang="ts">
import { useFieldFeedback } from './fieldFeedback'
import { isAxiosError } from 'axios'
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { View, Hide, Loading } from '@element-plus/icons-vue'
import { useUserStore } from '../../stores/user'
import { teacherReturnPath } from '../../router/returnPath'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const destination = computed(() => teacherReturnPath(router, route.query.next))
const account = ref('')
const password = ref('')
const remember = ref(true)
const show = ref(false)
const isSubmitting = ref(false)
const formRoot = ref<HTMLFormElement>()
const { errorMessage, clearError, flag, feedback } = useFieldFeedback(formRoot)

async function handleSubmit() {
  if (isSubmitting.value) return
  clearError()
  if (!account.value.trim()) return flag('account', '请填写教师工号')
  if (!password.value.trim()) return flag('password', '请填写密码')
  isSubmitting.value = true
  try {
    const user = await userStore.login({ username: account.value.trim(), password: password.value }, remember.value)
    if (user.userType === 'TEACHER') {
      await router.replace(destination.value || '/teacher')
    } else {
      userStore.clearAuth()
      errorMessage.value = '请使用教师账号登录文枢'
    }
  } catch (err) {
    if (isAxiosError(err)) {
      errorMessage.value = !err.response || err.response.status >= 500 ? '暂时无法连接教学服务，请稍后重试。'
        : err.response.data?.message || '登录失败，请核对教师工号与密码。'
    } else errorMessage.value = err instanceof Error ? err.message : '登录失败，请重试'
  } finally {
    isSubmitting.value = false
  }
}
</script>

<template>
  <main class="auth-page">
    <div class="auth-frame login">
      <aside>
        <h1><img src="/favicon.svg" alt="" width="38" height="38">文枢</h1>
        <p>教师工作台</p>
        <div class="lesson-art" aria-hidden="true">
          <div class="art-head"><span>Python 数据分析</span><b>多表数据合并</b></div>
          <svg viewBox="0 0 340 176" fill="none">
            <path d="M106 88H142C191 88 160 35 206 35H228M142 88C191 88 160 141 206 141H228" stroke="#9acbff" stroke-width="2"/>
            <path d="M216 30L222 35L216 40M216 136L222 141L216 146" stroke="#9acbff" stroke-width="2" stroke-linecap="round"/>
            <rect x="3" y="62" width="106" height="52" rx="12" fill="#fff"/>
            <rect x="228" y="9" width="108" height="52" rx="12" fill="#123888" stroke="#95bdff"/>
            <rect x="228" y="115" width="108" height="52" rx="12" fill="#123888" stroke="#95bdff"/>
            <g stroke="#2751bf" stroke-width="1.8">
              <circle cx="27" cy="88" r="5"/><path d="M32 88H45M42 88V93M38 88V91"/>
            </g>
            <circle cx="248" cy="35" r="9" stroke="#b6dcff"/><circle cx="259" cy="35" r="9" stroke="#b6dcff"/>
            <path d="M253.5 28a9 9 0 0 1 0 14a9 9 0 0 1 0-14" fill="#9cf3d3"/>
            <circle cx="248" cy="141" r="9" fill="#9cf3d3"/><circle cx="259" cy="141" r="9" stroke="#b6dcff"/>
            <g fill="white" font-size="15" font-weight="600"><text x="51" y="94" fill="#183d9d">连接键</text><text x="276" y="41">内连接</text><text x="276" y="147">左连接</text></g>
          </svg>
        </div>
      </aside>
      <section class="auth-panel">
        <header class="form-header">
          <h2>教师登录</h2>
          <p v-if="destination">登录后将继续打开你刚才访问的教师页面。</p>
          <p v-else>首次使用文枢？<RouterLink to="/register">注册教师账号</RouterLink></p>
        </header>
        <form ref="formRoot" novalidate @input="clearError" class="login-form" @submit.prevent="handleSubmit">
          <label for="teacher-id">教师工号</label>
          <div class="input-wrapper">
            <input id="teacher-id" ref="accountInput" v-model="account" name="account" v-bind="feedback('account')" autocomplete="username" autocapitalize="off" spellcheck="false"
              placeholder="请输入教师工号">
          </div>
          <label for="teacher-password">密码</label>
          <div class="input-wrapper">
            <input id="teacher-password" ref="passwordInput" v-model="password" :type="show ? 'text' : 'password'"
              name="password" v-bind="feedback('password')" autocomplete="current-password" placeholder="请输入密码">
            <button type="button" class="visibility-btn" :aria-label="show ? '隐藏密码' : '显示密码'"
              :title="show ? '隐藏密码' : '显示密码'" @click="show = !show">
              <el-icon><Hide v-if="show"/><View v-else/></el-icon>
            </button>
          </div>
          <div class="form-actions">
            <label class="remember-box"><input v-model="remember" name="remember" type="checkbox">保持登录</label>
            <RouterLink :to="{path:'/forgot-password', query:{next:destination}}">忘记密码？</RouterLink>
          </div>
          <div v-if="errorMessage" id="auth-problem" class="error-msg" role="alert">{{ errorMessage }}</div>
          <button type="submit" class="submit-btn" :disabled="isSubmitting">
            <el-icon v-if="isSubmitting" class="is-loading"><Loading /></el-icon>
            {{ isSubmitting ? '正在登录…' : destination ? '登录并继续' : '进入工作台' }}
          </button>
          <RouterLink v-if="destination" :to="{path:'/register', query:{next:destination}}">注册教师账号</RouterLink>
        </form>
      </section>
    </div>
  </main>
</template>

<style src="./auth.css"></style>
<style scoped>
.login { width: min(950px, 100%); }
.login aside { background: linear-gradient(145deg, #183b91, #2550bc 62%, #2d60d4); }
.lesson-art { margin: 72px -6% -8px; padding: 20px 6% 10px; background: radial-gradient(#ffffff2b 1px, transparent 1px) 0 0 / 18px 18px; }
.art-head { display: grid; gap: 5px; }
.art-head span { font-size: 14px; color: #d3e2ff; }
.art-head b { font-size: 24px; font-weight: 600; }
.lesson-art svg { display: block; width: 100%; }
.login-form > label { margin-bottom: -9px; font-weight: 500; }
.login .visibility-btn { padding: 10px; margin-right: -8px; font-size: 19px; }
.login .visibility-btn:hover { color: var(--blue); background: var(--wash); }
.login .auth-panel :is(.visibility-btn, .submit-btn) svg { fill: currentColor; stroke: none; }
.login .submit-btn { display: flex; align-items: center; justify-content: center; gap: 8px; font-size: 15px; min-height: 46px; }
.login .input-wrapper { transition: box-shadow .15s, border-color .15s; }
.login .remember-box { cursor: pointer; padding-block: 3px; }
@media(max-width:760px){.lesson-art { display: none; }}
</style>
