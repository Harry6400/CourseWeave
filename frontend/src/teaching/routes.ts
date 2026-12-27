import 'dayjs/locale/zh-cn'
import './components/fields.css'
import type { RouteRecordRaw } from 'vue-router'

const brain = [
  { label: '教学雷达', icon: 'chart', section: 'radar' },
  { label: '问课程', icon: 'qa', section: 'ask' },
  { label: '路径规划', icon: 'exam', section: 'planner' },
]

export const menu = [
  { label: '工作台', icon: 'desktop', path: '/teacher/workbench' },
  ...brain.map(({ label, icon, section }) => ({ label, icon, path: '/teacher/' + section })),
  { label: '课程管理', icon: 'book', path: '/teacher/courses' },
  { label: '班级对照', icon: 'compare', path: '/teacher/compare' },
  { label: '班级管理', icon: 'building', path: '/teacher/classes' },
  { label: '学生管理', icon: 'users', path: '/teacher/students' },
  { label: '教学资源', icon: 'folder', path: '/teacher/resources' },
  { label: '教学设计', icon: 'clipboard', path: '/teacher/studio' },
  { label: '知识图谱', icon: 'nodes', path: '/teacher/knowledge-graph' },
  { label: '备课审阅', icon: 'clipboard', path: '/teacher/assistant' },
]

export const routes: RouteRecordRaw[] = [
  {
    path: 'assistant',
    name: 'teacher-assistant',
    component: () => import('./views/TeacherAssistant.vue'),
    meta: { section: 'assistant' },
  },
  ...brain.map(
    ({ section }): RouteRecordRaw => ({
      path: section,
      name: 'teacher-' + section,
      component: () => import('./views/TeachingBrain.vue'),
      meta: { section },
      beforeEnter(to, from) {
        if (
          to.query.classId === undefined &&
          from.query.classId !== undefined &&
          (from.path === '/teacher/workbench' || brain.some((item) => item.section === from.meta.section))
        ) {
          return { path: to.path, query: { ...to.query, classId: from.query.classId }, hash: to.hash }
        }
      },
    }),
  ),
  {
    path: 'studio',
    name: 'teacher-studio',
    component: () => import('./views/TeachingStudio.vue'),
    meta: { section: 'studio' },
  },
  {
    path: 'workbench',
    name: 'teacher-workbench',
    component: () => import('./views/WorkbenchHome.vue'),
    meta: { section: 'workbench' },
  },
  {
    path: 'compare',
    name: 'teacher-compare',
    component: () => import('./views/TeacherCompareView.vue'),
    meta: { section: 'compare' },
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
