import { createRouter, createWebHistory } from 'vue-router'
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
    return JSON.parse((localStorage.getItem('user') || sessionStorage.getItem('user')) || 'null')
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
    return token && user ? userHomePath(user) : true
  }

  if (!token || !user) {
    if(to.path==='/teacher/api-keys')return {path:'/login',query:{next:'keys'}}
    if(to.name==='teacher-task-submissions'){
      return {path:'/login',query:{next:'grading',taskId:to.params.taskId,studentId:to.query.studentId,classId:to.query.classId}}
    }
    if(to.path==='/teacher/knowledge-graph'){
      return {path:'/login',query:{next:'knowledge',view:to.query.view,action:to.query.action,node:to.query.node}}
    }
    if(to.path==='/student/ai-assistant')return {path:'/login',query:{next:'chat'}}
    if(to.path==='/teacher/exams' && to.query.action==='ai')return {path:'/login',query:{next:'paper'}}
    if (to.path === '/teacher/grades') {
      const {tab,classId}=to.query
      return {path:'/login',query:{next:'grades',tab,classId}}
    }
    if (to.path === '/teacher/assistant') {
      const batch = typeof to.query.batch === 'string' && /^[0-9a-f]{64}$/.test(to.query.batch) ? to.query.batch : undefined
      return {path:'/login',query:{next:'assistant',batch,tab:to.query.tab,classId:to.query.classId}}
    }
    return '/login'
  }

  if (to.path.startsWith('/teacher') && user.userType !== 'TEACHER') {
    return '/student/home'
  }

  if (to.path.startsWith('/student') && user.userType !== 'STUDENT') {
    return '/teacher'
  }

  return true
})

export default router
