<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import { sendVerificationCode } from '../../api/auth'
import { useUserStore } from '../../stores/user'


const router = useRouter()
const route = useRoute()
const loginPage = computed(() => ({ path: '/login', query: { next: route.query.next } }))
const userStore = useUserStore()

const isSubmitting = ref(false)
const isSendingCode = ref(false)
const codeCountdown = ref(0)
const errorMessage = ref('')
let codeTimer: number | undefined

const form = reactive({
  school: '',
  identifier: '',
  email: '',
  code: '',
  password: '',
  confirmPassword: '',
  realName: '',
})

const universityOptions = [
  '东北大学',
  '清华大学',
  '北京大学',
  '浙江大学',
  '上海交通大学',
  '复旦大学',
  '哈尔滨工业大学',
]

const codeButtonText = computed(() => {
  if (isSendingCode.value) return '发送中...'
  return codeCountdown.value > 0 ? `${codeCountdown.value}s` : '获取验证码'
})
const isCodeButtonDisabled = computed(() => isSendingCode.value || codeCountdown.value > 0)
const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const startCodeCountdown = () => {
  codeCountdown.value = 60
  if (codeTimer) window.clearInterval(codeTimer)
  codeTimer = window.setInterval(() => {
    codeCountdown.value -= 1
    if (codeCountdown.value <= 0 && codeTimer) {
      window.clearInterval(codeTimer)
      codeTimer = undefined
    }
  }, 1000)
}

const handleCodeClick = async () => {
  errorMessage.value = ''

  if (!form.email.trim()) {
    errorMessage.value = '邮箱不能为空'
    return
  }
  if (!emailPattern.test(form.email.trim())) {
    errorMessage.value = '邮箱格式不正确'
    return
  }

  isSendingCode.value = true
  try {
    await sendVerificationCode({
      email: form.email.trim(),
      purpose: 'REGISTER',
    })
    startCodeCountdown()
    ElMessage.success({ message: '验证码已发送，请查收邮箱', duration: 2200 })
  } catch (err: any) {
    errorMessage.value = err?.message || '验证码发送失败，请稍后重试'
  } finally {
    isSendingCode.value = false
  }
}

const validateForm = () => {
  if (!form.school) return '学校不能为空'
  if (!form.identifier.trim()) return `工号不能为空`
  if (!form.email.trim()) return '邮箱不能为空'
  if (!emailPattern.test(form.email.trim())) return '邮箱格式不正确'
  if (!form.code.trim()) return '验证码不能为空'
  if (!form.password) return '密码不能为空'
  if (form.password.length < 6) return '密码长度不能少于6位'
  if (!form.confirmPassword) return '确认密码不能为空'
  if (form.password !== form.confirmPassword) return '两次密码必须一致'

  return ''
}

const handleSubmit = async () => {
  errorMessage.value = ''

  const message = validateForm()
  if (message) {
    errorMessage.value = message
    return
  }

  isSubmitting.value = true

  try {
    await userStore.register({
      userType: 'TEACHER',
      school: form.school,
      teacherNo: form.identifier.trim(),
      email: form.email.trim(),
      code: form.code.trim(),
      password: form.password,
      confirmPassword: form.confirmPassword,
      realName: form.realName.trim() || undefined,
    })

    ElMessage.success({ message: '注册成功，请登录', duration: 2200 })
    router.push(loginPage.value)
  } catch (err: any) {
    errorMessage.value = err?.message || '注册失败，请重试'
  } finally {
    isSubmitting.value = false
  }
}

onBeforeUnmount(() => {
  if (codeTimer) window.clearInterval(codeTimer)
})
</script>

<template>
  <main class="auth-page">
    <div class="auth-frame">
      <aside>
        <h1><img src="/favicon.svg" alt="" width="38" height="38">文枢</h1>
        <p>教师工作台</p>
        <img class="auth-art" src="/tables.svg" alt="">
      </aside>
      <section class="auth-panel">
        <h2 class="register-title">教师注册</h2>

        <form class="register-form" @submit.prevent="handleSubmit">
          <div class="register-field" :class="{ placeholder: !form.school }">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <path d="M3 10.5 12 4l9 6.5" />
                <path d="M5 10v9h14v-9" />
                <path d="M9 19v-5h6v5" />
              </svg>
            </span>
            <label for="school">学校</label>
            <select id="school" v-model="form.school" name="school">
              <option value="" disabled>请选择学校</option>
              <option v-for="university in universityOptions" :key="university" :value="university">
                {{ university }}
              </option>
            </select>
          </div>

          <div class="register-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <circle cx="12" cy="8" r="4" />
                <path d="M4 20c1.5-4 4.2-6 8-6s6.5 2 8 6" />
              </svg>
            </span>
            <label for="identifier">工号</label>
            <input
              id="identifier"
              v-model="form.identifier"
              type="text"
              name="identifier"
              aria-label="请输入工号" placeholder="请输入工号"
            />
          </div>

          <div class="register-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <rect x="3" y="5" width="18" height="14" rx="2" />
                <path d="m4 7 8 6 8-6" />
              </svg>
            </span>
            <label for="email">邮箱</label>
            <input
              id="email"
              v-model="form.email"
              type="email"
              name="email"
              autocomplete="email"
              aria-label="请输入邮箱" placeholder="请输入邮箱"
            />
          </div>

          <div class="code-row">
            <div class="register-field">
              <span class="field-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24">
                  <rect x="5" y="4" width="14" height="16" rx="2" />
                  <path d="M9 9h6" />
                  <path d="M9 13h6" />
                  <path d="M9 17h3" />
                </svg>
              </span>
              <label for="code">验证码</label>
              <input
                id="code"
                v-model="form.code"
                type="text"
                name="code"
                aria-label="请输入验证码" placeholder="请输入验证码"
              />
            </div>
            <button
              type="button"
              class="code-btn"
              :disabled="isCodeButtonDisabled"
              @click="handleCodeClick"
            >
              {{ codeButtonText }}
            </button>
          </div>

          <div class="register-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <rect x="5" y="11" width="14" height="9" rx="2" />
                <path d="M8 11V8a4 4 0 0 1 8 0v3" />
              </svg>
            </span>
            <label for="password">密码</label>
            <input
              id="password"
              v-model="form.password"
              type="password"
              name="password"
              autocomplete="new-password"
              aria-label="请输入密码" placeholder="请输入密码"
            />
          </div>

          <div class="register-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <rect x="5" y="11" width="14" height="9" rx="2" />
                <path d="M8 11V8a4 4 0 0 1 8 0v3" />
              </svg>
            </span>
            <label for="confirmPassword">确认密码</label>
            <input
              id="confirmPassword"
              v-model="form.confirmPassword"
              type="password"
              name="confirmPassword"
              autocomplete="new-password"
              aria-label="请再次输入密码" placeholder="请再次输入密码"
            />
          </div>

          <Transition name="fade">
            <div v-if="errorMessage" class="error-msg" role="alert">{{ errorMessage }}</div>
          </Transition>

          <button type="submit" class="submit-btn" :disabled="isSubmitting">
            <span v-if="isSubmitting" class="spinner"></span>
            {{ isSubmitting ? '正在提交...' : '立即注册' }}
          </button>

          <RouterLink class="login-link" :to="loginPage">返回登录</RouterLink>
        </form>
      </section>
    </div>
  </main>
</template>

<style src="./auth.css"></style>
