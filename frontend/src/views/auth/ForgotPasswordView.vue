<script setup lang="ts">
import { useFieldFeedback } from './fieldFeedback'
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import { resetPassword, sendVerificationCode } from '../../api/auth'

const router = useRouter()
const route = useRoute()
const loginPage = computed(() => ({ path: '/login', query: { next: route.query.next } }))

const isSubmitting = ref(false)
const isSendingCode = ref(false)
const codeCountdown = ref(0)
const formRoot = ref<HTMLFormElement>()
const { errorMessage, clearError, flag, feedback, focusField } = useFieldFeedback(formRoot)
const showPassword = ref(false)
const showConfirmPassword = ref(false)
let codeTimer: number | undefined

const form = reactive({
  email: '',
  code: '',
  password: '',
  confirmPassword: '',
})

const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const passwordPattern = /^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d]{6,20}$/
const codeButtonText = computed(() => {
  if (isSendingCode.value) return '发送中…'
  return codeCountdown.value > 0 ? `${codeCountdown.value}s` : '获取验证码'
})
const isCodeButtonDisabled = computed(() => isSendingCode.value || codeCountdown.value > 0)

const validateEmail = () => {
  if (!form.email.trim()) return '请填写注册邮箱'
  if (!emailPattern.test(form.email.trim())) return '请检查邮箱地址，例如 teacher@example.com'
  return ''
}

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
  if (isCodeButtonDisabled.value) return
  clearError()
  const problem = validateEmail()
  if (problem) return flag('email', problem)

  isSendingCode.value = true
  try {
    await sendVerificationCode({
      email: form.email.trim(),
      purpose: 'RESET_PASSWORD',
    })
    startCodeCountdown()
    focusField('code')
    ElMessage.success({ message: '验证码已发送，请查收邮箱', duration: 2200 })
  } catch (err: any) {
    errorMessage.value = err?.message || '验证码发送失败，请稍后重试'
  } finally {
    isSendingCode.value = false
  }
}

const handleSubmit = async () => {
  if (isSubmitting.value) return
  clearError()
  const problem = validateEmail()
  if (problem) return flag('email', problem)
  if (!form.code.trim()) return flag('code', '请填写邮箱验证码')
  if (!passwordPattern.test(form.password)) return flag('password', '请用字母和数字组合设置 6 至 20 位新密码')
  if (!form.confirmPassword) return flag('confirmPassword', '请再次输入密码')
  if (form.password !== form.confirmPassword) return flag('confirmPassword', '两次输入不一致，请核对密码')

  isSubmitting.value = true

  try {
    await resetPassword({
      email: form.email.trim(),
      code: form.code.trim(),
      password: form.password,
      confirmPassword: form.confirmPassword,
    })
    ElMessage.success({ message: '密码重置成功，请返回登录', duration: 2200 })
    router.push(loginPage.value)
  } catch (err: any) {
    errorMessage.value = err?.message || '密码重置失败，请重试'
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
        <img class="auth-art" src="/tables.svg" width="360" height="210" alt="">
      </aside>
      <section class="auth-panel">
        <header class="forgot-header">
          <h2>忘记密码</h2>
          <p>请使用注册邮箱接收验证码。新密码需用字母和数字组合，共 6 至 20 位。</p>
        </header>

        <form ref="formRoot" novalidate @input="clearError" class="forgot-form" @submit.prevent="handleSubmit">
          <div class="forgot-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <rect x="3" y="5" width="18" height="14" rx="2" />
                <path d="m4 7 8 6 8-6" />
              </svg>
            </span>
            <input
              v-model="form.email"
              type="email"
              name="email" v-bind="feedback('email')"
              autocomplete="email" autocapitalize="off" spellcheck="false"
              aria-label="请输入邮箱地址" placeholder="请输入邮箱地址"
            />
          </div>

          <div class="code-row">
            <div class="forgot-field">
              <span class="field-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24">
                  <rect x="5" y="4" width="14" height="16" rx="2" />
                  <path d="M9 9h6" />
                  <path d="M9 13h6" />
                  <path d="M9 17h3" />
                </svg>
              </span>
              <input
                v-model="form.code"
                type="text"
                name="code" v-bind="feedback('code')" autocomplete="one-time-code" spellcheck="false" autocapitalize="off"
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

          <div class="forgot-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <rect x="5" y="11" width="14" height="9" rx="2" />
                <path d="M8 11V8a4 4 0 0 1 8 0v3" />
              </svg>
            </span>
            <input
              v-model="form.password"
              :type="showPassword ? 'text' : 'password'"
              name="password" v-bind="feedback('password')"
              autocomplete="new-password"
              aria-label="请输入新密码" placeholder="请输入新密码"
            />
            <button
              type="button"
              class="visibility-btn"
              :aria-label="showPassword ? '隐藏新密码' : '显示新密码'"
              @click="showPassword = !showPassword"
            >
              <svg viewBox="0 0 24 24">
                <path d="M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6S2 12 2 12Z" />
                <circle cx="12" cy="12" r="3" />
                <path v-if="!showPassword" d="M4 20 20 4" />
              </svg>
            </button>
          </div>

          <div class="forgot-field">
            <span class="field-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24">
                <rect x="5" y="11" width="14" height="9" rx="2" />
                <path d="M8 11V8a4 4 0 0 1 8 0v3" />
              </svg>
            </span>
            <input
              v-model="form.confirmPassword"
              :type="showConfirmPassword ? 'text' : 'password'"
              name="confirmPassword" v-bind="feedback('confirmPassword')"
              autocomplete="new-password"
              aria-label="请再次输入新密码" placeholder="请再次输入新密码"
            />
            <button
              type="button"
              class="visibility-btn"
              :aria-label="showConfirmPassword ? '隐藏确认新密码' : '显示确认新密码'"
              @click="showConfirmPassword = !showConfirmPassword"
            >
              <svg viewBox="0 0 24 24">
                <path d="M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6S2 12 2 12Z" />
                <circle cx="12" cy="12" r="3" />
                <path v-if="!showConfirmPassword" d="M4 20 20 4" />
              </svg>
            </button>
          </div>

          <Transition name="fade">
            <div v-if="errorMessage" id="auth-problem" class="error-msg" role="alert">{{ errorMessage }}</div>
          </Transition>

          <button type="submit" class="submit-btn" :disabled="isSubmitting">
            <span v-if="isSubmitting" class="spinner"></span>
            {{ isSubmitting ? '正在重置…' : '重置密码' }}
          </button>

          <RouterLink class="login-link" :to="loginPage">返回登录</RouterLink>
        </form>
      </section>
    </div>
  </main>
</template>

<style src="./auth.css"></style>
