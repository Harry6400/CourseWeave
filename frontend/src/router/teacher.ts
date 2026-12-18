import type { RouteRecordRaw } from 'vue-router'

const teacherLayout = () => import('../views/teacher/TeacherLayout.vue')
const teacherWorkbench = () => import('../views/teacher/TeacherWorkbenchView.vue')
const teacherCourses = () => import('../views/teacher/TeacherCoursesView.vue')
const teacherCourseClasses = () => import('../views/teacher/TeacherCourseClassesView.vue')
const teacherCourseCatalog = () => import('../views/teacher/TeacherCourseCatalogView.vue')
const teacherResources = () => import('../views/teacher/TeacherResourcesView.vue')
const teacherStudents = () => import('../views/teacher/TeacherStudentsView.vue')
const teacherClasses = () => import('../views/teacher/TeacherClassesView.vue')
const teacherKnowledgeGraph = () => import('../views/teacher/TeacherKnowledgeGraphView.vue')
const teacherProfile = () => import('../views/teacher/TeacherProfileView.vue')

const teacherRoutes: RouteRecordRaw[] = [
  {
    path: '/teacher/home',
    redirect: '/teacher/workbench',
  },
  {
    path: '/teacher',
    component: teacherLayout,
    redirect: '/teacher/workbench',
    children: [
      {
        path: 'workbench',
        name: 'teacher-workbench',
        component: teacherWorkbench,
        meta: { section: 'workbench' },
      },
      {
        path: 'courses',
        name: 'teacher-courses',
        component: teacherCourses,
        meta: { section: 'courses' },
      },
      {
        path: 'courses/:courseId/classes',
        name: 'teacher-course-classes',
        component: teacherCourseClasses,
        meta: { section: 'courses' },
      },
      {
        path: 'courses/:courseId/catalog',
        name: 'teacher-course-catalog',
        component: teacherCourseCatalog,
        meta: { section: 'courses' },
      },
      {
        path: 'classes',
        name: 'teacher-classes',
        component: teacherClasses,
        meta: { section: 'classes' },
      },
      {
        path: 'students',
        name: 'teacher-students',
        component: teacherStudents,
        meta: { section: 'students' },
      },
      {
        path: 'resources',
        name: 'teacher-resources',
        component: teacherResources,
        meta: { section: 'resources' },
      },
      {
        path: 'knowledge-graph',
        name: 'teacher-knowledge-graph',
        component: teacherKnowledgeGraph,
        meta: { section: 'knowledge-graph' },
      },
      {
        path: 'profile',
        name: 'teacher-profile',
        component: teacherProfile,
        meta: { section: 'profile' },
      },
    ],
  },
]

export default teacherRoutes
