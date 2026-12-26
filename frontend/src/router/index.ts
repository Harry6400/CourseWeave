import { createRouter, createWebHistory } from 'vue-router'
import commonRoutes, { fallbackRoute } from './common'
import teacherRoutes from './teacher'

const router = createRouter({
  history: createWebHistory(),
  routes: [...commonRoutes, ...teacherRoutes, fallbackRoute],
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

router.beforeEach((to) => {
  const token = localStorage.getItem('token') || sessionStorage.getItem('token')
  const authenticated = token && readStoredUser()?.userType === 'TEACHER'
  if (publicPaths.has(to.path)) return authenticated ? '/teacher' : true
  return authenticated ? true : { path: '/login', query: { next: to.fullPath } }
})

export default router
