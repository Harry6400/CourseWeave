<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'

const router = useRouter()
const userStore = useUserStore()

const account = ref('')
const password = ref('')
const remember = ref(true)
const isSubmitting = ref(false)
const errorMessage = ref('')

const canSubmit = computed(() => account.value.trim() !== '' && password.value.trim() !== '')

const handleSubmit = async () => {
  errorMessage.value = ''

  if (!canSubmit.value) {
    errorMessage.value = '请输入账号和密码'
    return
  }

  isSubmitting.value = true

  try {
    const user = await userStore.login({
      username: account.value.trim(),
      password: password.value,
    }, remember.value)

    if (user.userType === 'TEACHER') {
      router.push('/teacher')
    } else {
      userStore.clearAuth()
      errorMessage.value = '请使用教师账号登录文枢'
    }
  } catch (err: any) {
    errorMessage.value = err?.message || '登录失败，请重试'
  } finally {
    isSubmitting.value = false
  }
}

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
        <header class="form-header">
          <h2>教师登录</h2>
          <p>使用教师工号和密码进入文枢</p>
        </header>

        <form class="login-form" @submit.prevent="handleSubmit">
          <div class="input-wrapper">
            <input
              v-model="account"
              type="text"
              name="account"
              autocomplete="username"
              aria-label="教师工号" placeholder="教师工号"
            />
          </div>

          <div class="input-wrapper">
            <input
              v-model="password"
              type="password"
              name="password"
              autocomplete="current-password"
              aria-label="密码" placeholder="密码"
            />
          </div>

          <div class="form-actions">
            <label class="remember-box">
              <input v-model="remember" type="checkbox" />
              <span class="checkbox-custom"></span>
              <span>保持登录</span>
            </label>
            <div class="action-links">
              <a href="/forgot-password" class="forgot-link">忘记密码？</a>
              <a href="/register" class="forgot-link">立即注册</a>
            </div>
          </div>

          <Transition name="fade">
            <div v-if="errorMessage" class="error-msg" role="alert">{{ errorMessage }}</div>
          </Transition>

          <button type="submit" class="submit-btn" :disabled="isSubmitting">
            <span v-if="isSubmitting" class="spinner"></span>
            {{ isSubmitting ? '正在进入...' : '进入系统' }}
          </button>
        </form>
      </section>
    </div>
  </main>
</template>

<style src="./auth.css"></style>
