<script setup lang="ts">
import AuthFrame from './AuthFrame.vue'
import KnowledgeSky from './KnowledgeSky.vue'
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
      const {next,batch,tab,classId,view,action,node,taskId,studentId}=router.currentRoute.value.query
      const id=(value:unknown)=>typeof value==='string' && /^[1-9][0-9]{0,14}$/.test(value)?value:undefined
      if(next==='grading' && id(taskId)){
        router.replace({name:'teacher-task-submissions',params:{taskId:id(taskId)},query:{classId:id(classId),studentId:id(studentId)}})
      } else if(next==='knowledge'){
        router.replace({path:'/teacher/knowledge-graph',query:{
          view:view==='globe'?'globe':undefined,action:action==='import'?'import':undefined,
          node:typeof node==='string'?node.slice(0,100):undefined
        }})
      } else if(next==='keys'){
        router.replace('/teacher/api-keys')
      } else if(next==='paper'){
        router.replace('/teacher/exams?tab=papers&action=ai')
      } else if (next==='grades') {
        router.replace({path:'/teacher/grades',query:{
          tab:typeof tab==='string' && ['student','tasks','analysis','mastery','weights'].includes(tab)?tab:undefined,
          classId:typeof classId==='string' && /^[1-9][0-9]*$/.test(classId)?classId:undefined,
        }})
      } else if (next==='assistant') {
        router.replace({path:'/teacher/assistant',query:typeof batch==='string' && /^[0-9a-f]{64}$/.test(batch) ? {batch} : {
          tab:typeof tab==='string' && ['today','evidence','review','checks','notes'].includes(tab)?tab:undefined,
          classId:typeof classId==='string' && /^[1-9][0-9]*$/.test(classId)?classId:undefined
        }})
      } else router.push('/teacher')
    } else {
      router.push(router.currentRoute.value.query.next==='chat'?'/student/ai-assistant':'/student/home')
    }
  } catch (err: any) {
    errorMessage.value = err?.message || '登录失败，请重试'
  } finally {
    isSubmitting.value = false
  }
}

</script>

<template>
  <AuthFrame title="登录文枢">
    <template #illustration><KnowledgeSky /></template>
    <p class="course-name">Python 编程与数据分析基础</p>
    <form class="login-form" @submit.prevent="handleSubmit">
      <div class="input-wrapper">
        <input
          v-model="account"
          type="text"
          name="account"
          autocomplete="username"
          aria-label="工号或学号" placeholder="工号或学号"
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
          <span>记住状态</span>
        </label>
        <div class="action-links">
          <a href="/forgot-password" class="forgot-link">忘记密码</a>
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
  </AuthFrame>
</template>
<style scoped>
.course-name{color:#4a666a;margin:-16px 0 26px}
.action-links{display:flex;gap:16px}
.error-msg{color:#ad3d2e;font-size:14px}
.form-actions{flex-wrap:wrap;gap:10px}
.login-form .input-wrapper { transition: border-color .18s, box-shadow .18s; }
.login-form .input-wrapper:focus-within { outline: none; box-shadow: 0 0 0 3px rgb(8 120 107 / 15%); }
@media (prefers-reduced-motion: reduce) {
  .login-form .input-wrapper { transition: none; }
}
@media(max-width:380px){.action-links{gap:9px}}
</style>
