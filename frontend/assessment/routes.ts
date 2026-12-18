import type { RouteRecordRaw } from 'vue-router'

export const menu = [
  { label: '任务中心', icon: 'clipboard', path: '/teacher/tasks' },
  { label: '题库组卷', icon: 'exam', path: '/teacher/exams' },
  { label: '成绩分析', icon: 'chart', path: '/teacher/grades' },
  { label: '互动答疑', icon: 'qa', path: '/teacher/qa' },
]

export const routes: RouteRecordRaw[] = [
  {
    path: 'tasks',
    name: 'teacher-tasks',
    component: () => import('./views/teacher/TeacherTasksView.vue'),
    meta: { section: 'tasks' },
  },
  {
    path: 'tasks/:taskId/submissions',
    name: 'teacher-task-submissions',
    component: () => import('./views/teacher/TeacherTaskSubmissionsView.vue'),
    meta: { section: 'tasks' },
  },
  {
    path: 'exams',
    name: 'teacher-exams',
    component: () => import('./views/teacher/TeacherExamsView.vue'),
    meta: { section: 'exams' },
  },
  {
    path: 'exams/compose',
    name: 'teacher-paper-compose',
    component: () => import('./views/teacher/TeacherPaperComposeView.vue'),
    meta: { section: 'exams' },
  },
  {
    path: 'exams/compose/auto',
    name: 'teacher-auto-paper-compose',
    component: () => import('./views/teacher/TeacherAutoPaperComposeView.vue'),
    meta: { section: 'exams' },
  },
  {
    path: 'grades',
    name: 'teacher-grades',
    component: () => import('./views/teacher/TeacherGradesView.vue'),
    meta: { section: 'grades' },
  },
  {
    path: 'qa',
    name: 'teacher-qa',
    component: () => import('./views/teacher/TeacherQaView.vue'),
    meta: { section: 'qa' },
  },
  {
    path: 'qa/meetings/:id',
    name: 'teacher-qa-meeting',
    component: () => import('./views/teacher/TeacherQaMeetingView.vue'),
    meta: { section: 'qa' },
  },
]
