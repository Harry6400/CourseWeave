import type { RouteRecordRaw } from 'vue-router'
import { routes as teaching } from '../teaching/routes'
import { routes as assessment } from '@assessment-routes'

const teacherRoutes: RouteRecordRaw[] = [
  { path: '/teacher/home', redirect: '/teacher/workbench' },
  {
    path: '/teacher',
    component: () => import('../views/teacher/TeacherLayout.vue'),
    redirect: '/teacher/workbench',
    children: [
      ...teaching,
      ...assessment,
      {
        path: 'profile',
        name: 'teacher-profile',
        component: () => import('../views/teacher/TeacherProfileView.vue'),
        meta: { section: 'profile' },
      },
    ],
  },
]

export default teacherRoutes
