<script setup lang="ts">
import { isTeacherEntry } from '../../router/entry'
import AuthFrame from './AuthFrame.vue'
import KnowledgeSky from './KnowledgeSky.vue'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'

const router = useRouter()
const userStore = useUserStore()

const studentSession = computed(() => userStore.state.user?.userType === 'STUDENT' && !!userStore.state.token)
const teacherEntry = computed(() => isTeacherEntry(router.currentRoute.value.query.next) || studentSession.value)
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
    }, remember.value, teacherEntry.value)

    if (user.userType === 'TEACHER') {
      const {next,batch,tab,classId,view,action,node,knowledgeNodeId,taskId,studentId,report,lesson,reteach}=router.currentRoute.value.query
      const id=(value:unknown)=>typeof value==='string' && /^[1-9][0-9]{0,14}$/.test(value)?value:undefined
      const page = router.currentRoute.value.query.page
      if (next === 'teacher' && typeof page === 'string' && page.startsWith('/teacher/') &&
          router.resolve(page).matched.some(record => record.path === '/teacher')) {
        const status = router.currentRoute.value.query.status
        router.replace({path: page, query: {
          classId:id(classId), tab: page === '/teacher/exams' && (tab === 'classes' || tab === 'papers') ? tab : undefined,
          status: page === '/teacher/qa' && status === 'OPEN' ? status : undefined,
        }})
      } else if(next==='grading' && id(taskId)){
        router.replace({name:'teacher-task-submissions',params:{taskId:id(taskId)},query:{classId:id(classId),studentId:id(studentId)}})
      } else if(next==='knowledge'){
        router.replace({path:'/teacher/knowledge-graph',query:{
          classId:id(classId),knowledgeNodeId:id(knowledgeNodeId)??id(node),chapter:id(router.currentRoute.value.query.chapter),view:view==='network'||view==='diagnosis'||view==='globe'||view==='list'||view==='mastery'?view:undefined,action:action==='import'?'import':undefined,
          node:typeof node==='string'?node.slice(0,100):undefined
        }})
      } else if(next==='keys'){
        router.replace('/teacher/api-keys')
      } else if(next==='paper'){
        router.replace({path:'/teacher/exams',query:{tab:'papers',action:'ai',classId:id(classId)}})
      } else if (next==='grades') {
        router.replace({path:'/teacher/grades',query:{
          studentId:id(studentId),taskId:id(taskId),tab:typeof tab==='string' && ['student','tasks','analysis','mastery','weights'].includes(tab)?tab:undefined,
          classId:typeof classId==='string' && /^[1-9][0-9]*$/.test(classId)?classId:undefined,
        }})
      } else if (next==='assistant') {
        router.replace({path:'/teacher/assistant',query:typeof batch==='string' && /^[0-9a-f]{64}$/.test(batch) ? {batch} : {
          report:typeof report==='string'&&/^[a-f0-9]{64}$/.test(report)?report:undefined,
          lesson:typeof lesson==='string'&&/^[a-zA-Z0-9_-]{1,100}$/.test(lesson)?lesson:undefined,
          reteach:id(reteach),taskId:id(taskId),tab:typeof tab==='string' && ['today','evidence','review','checks','notes'].includes(tab)?tab:undefined,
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
  <AuthFrame :title="teacherEntry ? '教师登录' : '登录文枢'">
    <template #illustration><KnowledgeSky /></template>
    <p class="course-name">Python 编程与数据分析基础</p>
    <p v-if="studentSession" class="switch-account">
      当前为学生账号，登录后将切换到教师端。
      <RouterLink to="/student/home">继续使用学生端</RouterLink>
    </p>
    <form class="login-form" @submit.prevent="handleSubmit">
      <div class="input-wrapper">
        <input
          v-model="account"
          type="text"
          name="account"
          autocomplete="username"
          :aria-label="teacherEntry ? '教师工号' : '工号或学号'"
          :placeholder="teacherEntry ? '教师工号' : '工号或学号'"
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
.switch-account{margin:0 0 16px;color:#40565f;font-size:14px;line-height:1.7}
.switch-account a{color:var(--el-color-primary);white-space:nowrap}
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
