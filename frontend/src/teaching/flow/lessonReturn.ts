import { onBeforeUnmount } from 'vue'
import type { RouteLocationNormalizedLoaded as Route, Router } from 'vue-router'

interface Lesson {
  courseId: number
  classId: number
  v: number
  revision: number
  duration: number
  target: number
  period: number
  lesson: string
  focus: number
}

interface Visit { lesson: Lesson; path: string }
const visits = new WeakMap<Route, Visit>()
const returned = new WeakSet<Route>()

function matches(route: Route, lesson: Lesson) {
  const q = route.query
  if (q.classId !== String(lesson.classId) || q.v !== String(lesson.v)) return false
  if (route.path === '/teacher/resources') {
    return q.courseId === String(lesson.courseId) && q.nodeId === String(lesson.focus)
      && q.lesson === lesson.lesson && q.action === undefined
  }
  return route.path === '/teacher/studio' && q.map === String(lesson.courseId)
    && q.topics === lesson.lesson && q.panel === undefined && q.review === undefined
}

// Only a successful navigation from the active planner can establish a return path.
// Keep the original schedule in this tab, outside the resource and notebook URLs.
export function useLessonDeparture(router: Router, capture: () => Lesson | undefined) {
  if (!router.currentRoute) return
  const remove = router.afterEach((to, from, failed) => {
    if (failed || from.path !== '/teacher/planner' || to.path === from.path) return
    const lesson = capture()
    if (!lesson || !matches(to, lesson)) return
    const path = router.resolve({ path: from.path, query: { ...lesson } }).fullPath
    const visit = { lesson, path }
    visits.set(to, visit)
    const stop = router.afterEach((next, previous, failure) => {
      if (failure) return
      // The notebook removes its one-use selection after reviewing it.
      const cleaned = previous.path === '/teacher/studio' && next.path === previous.path
        && next.query.classId === String(lesson.classId) && Object.keys(next.query).length === 1
      if (visits.get(previous) === visit && (cleaned || matches(next, lesson))) {
        visits.set(next, visit)
        return
      }
      if (next.fullPath === path || next.fullPath === from.fullPath) returned.add(next)
      stop()
    })
  })
  onBeforeUnmount(remove)
  return returned.has(router.currentRoute.value)
}

export function lessonReturn(route: Route, courseId: number, classId: number, version: number) {
  const visit = visits.get(route)
  if (!visit) return
  const { lesson, path } = visit
  if (lesson.courseId === courseId && lesson.classId === classId && lesson.v === version)
    return { path, period: lesson.period, duration: lesson.duration }
}
