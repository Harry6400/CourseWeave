import { createRouter, createWebHistory } from 'vue-router'
import { isTeacherEntry } from './entry'
import commonRoutes, { fallbackRoute } from './common'
import studentRoutes from './student'
import teacherRoutes from './teacher'

const router = createRouter({
  history: createWebHistory(),
  routes: [...commonRoutes, ...studentRoutes, ...teacherRoutes, fallbackRoute],
})

type StoredUser = {
  userType?: 'STUDENT' | 'TEACHER'
}

const publicPaths = new Set(['/login', '/register', '/forgot-password'])

function readStoredUser(): StoredUser | null {
  try {
    return JSON.parse(((localStorage.getItem('token') ? localStorage : sessionStorage).getItem('user')) || 'null')
  } catch {
    return null
  }
}

function userHomePath(user: StoredUser | null) {
  return user?.userType === 'TEACHER' ? '/teacher' : '/student/home'
}

router.beforeEach((to) => {
  const token = localStorage.getItem('token') || sessionStorage.getItem('token')
  const user = readStoredUser()

  if (publicPaths.has(to.path)) {
    if (to.path === '/login' && !to.query.changed && user?.userType === 'STUDENT' &&
        (!to.query.next || isTeacherEntry(to.query.next))) return true
    return token && user ? userHomePath(user) : true
  }

  if (!token || !user || (to.path.startsWith('/teacher/') && user.userType !== 'TEACHER')) {
    if(to.path==='/teacher/api-keys')return {path:'/login',query:{next:'keys'}}
    if(to.name==='teacher-task-submissions'){
      return {path:'/login',query:{next:'grading',taskId:to.params.taskId,studentId:to.query.studentId,classId:to.query.classId}}
    }
    if(to.path==='/teacher/knowledge-graph'){
      return {path:'/login',query:{next:'knowledge',chapter:to.query.chapter,view:to.query.view,action:to.query.action,node:to.query.node,knowledgeNodeId:to.query.knowledgeNodeId,classId:to.query.classId}}
    }
    if(to.path==='/student/ai-assistant')return {path:'/login',query:{next:'chat'}}
    if(to.path==='/teacher/exams' && to.query.action==='ai')return {path:'/login',query:{next:'paper',classId:to.query.classId}}
    if (to.path === '/teacher/grades') {
      const {tab,classId,studentId,taskId}=to.query
      return {path:'/login',query:{next:'grades',tab,classId,studentId,taskId}}
    }
    if (to.path === '/teacher/assistant') {
      const batch = typeof to.query.batch === 'string' && /^[0-9a-f]{64}$/.test(to.query.batch) ? to.query.batch : undefined
      return {path:'/login',query:{next:'assistant',batch,report:to.query.report,lesson:to.query.lesson,reteach:to.query.reteach,taskId:to.query.taskId,tab:to.query.tab,classId:to.query.classId}}
    }
    if (to.path.startsWith('/teacher/')) {
      return { path: '/login', query: { next: 'teacher', page: to.path, classId:to.query.classId,
        tab: to.path === '/teacher/exams' ? to.query.tab : undefined,
        status: to.path === '/teacher/qa' ? to.query.status : undefined } }
    }
    return '/login'
  }

  if (to.path.startsWith('/student') && user.userType !== 'STUDENT') {
    return '/teacher'
  }

  return true
})

export default router
