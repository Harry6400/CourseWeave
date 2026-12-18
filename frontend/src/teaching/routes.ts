import type { RouteRecordRaw } from 'vue-router'

export const menu = [
  { label: '工作台', icon: 'desktop', path: '/teacher/workbench' },
  { label: '课程管理', icon: 'book', path: '/teacher/courses' },
  { label: '班级管理', icon: 'building', path: '/teacher/classes' },
  { label: '学生管理', icon: 'users', path: '/teacher/students' },
  { label: '教学资源', icon: 'folder', path: '/teacher/resources' },
  { label: '知识图谱', icon: 'nodes', path: '/teacher/knowledge-graph' },
]

export const routes: RouteRecordRaw[] = [
  {
    path: 'workbench',
    name: 'teacher-workbench',
    component: () => import('./views/TeacherWorkbenchView.vue'),
    meta: { section: 'workbench' },
  },
  {
    path: 'courses',
    name: 'teacher-courses',
    component: () => import('./views/TeacherCoursesView.vue'),
    meta: { section: 'courses' },
  },
  {
    path: 'courses/:courseId/classes',
    name: 'teacher-course-classes',
    component: () => import('./views/TeacherCourseClassesView.vue'),
    meta: { section: 'courses' },
  },
  {
    path: 'courses/:courseId/catalog',
    name: 'teacher-course-catalog',
    component: () => import('./views/TeacherCourseCatalogView.vue'),
    meta: { section: 'courses' },
  },
  {
    path: 'classes',
    name: 'teacher-classes',
    component: () => import('./views/TeacherClassesView.vue'),
    meta: { section: 'classes' },
  },
  {
    path: 'students',
    name: 'teacher-students',
    component: () => import('./views/TeacherStudentsView.vue'),
    meta: { section: 'students' },
  },
  {
    path: 'resources',
    name: 'teacher-resources',
    component: () => import('./views/TeacherResourcesView.vue'),
    meta: { section: 'resources' },
  },
  {
    path: 'knowledge-graph',
    name: 'teacher-knowledge-graph',
    component: () => import('./views/TeacherKnowledgeGraphView.vue'),
    meta: { section: 'knowledge-graph' },
  },
]
