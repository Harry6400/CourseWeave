import { inject, onBeforeUnmount } from 'vue'
import { routerKey, type RouteLocationNormalizedLoaded } from 'vue-router'

type Target = { courseId: number; classId: number; graphVersion: number; nodeId: number }
type Visit<T> = { target: Target; data: T; href: string }

/** A page may restore its own state only on a direct return from its citation.
 * Private text stays out of the URL, history state and browser storage. */
export function createCitationReturn<T>() {
  const visits = new WeakMap<RouteLocationNormalizedLoaded, Visit<T>>()
  return function useCitationReturn(capture: (target: Target) => T | undefined) {
    const router = inject(routerKey, null)
    if (!router?.currentRoute) return
    const origin = router.currentRoute.value
    const restored = visits.get(origin)
    visits.delete(origin)
    const remove = router.afterEach((to, from, failure) => {
      if (failure || from.path !== origin.path || to.path !== '/teacher/resources' || to.query.action !== 'locate') return
      const { courseId, classId, v, nodeId } = to.query
      if (![courseId, classId, v, nodeId].every((id) =>
        typeof id === 'string' && /^(0|[1-9]\d*)$/.test(id) && Number.isSafeInteger(Number(id)))) return
      const target = { courseId: Number(courseId), classId: Number(classId), graphVersion: Number(v), nodeId: Number(nodeId) }
      const data = capture(target)
      if (data === undefined) return
      const visit = { target, data, href: router.resolve(to.fullPath).href }
      const stop = router.afterEach((next, _previous, failed) => {
        if (failed) return
        // Closing the reader replaces the location with the same topic's resource list.
        if (next.path === to.path && next.query.action == null &&
            ['courseId', 'classId', 'v', 'nodeId'].every((key) => next.query[key] === to.query[key])) return
        stop()
        if (next.fullPath === from.fullPath) visits.set(next, visit)
      })
    })
    onBeforeUnmount(remove)
    return restored
  }
}

export const useTopicReturn = createCitationReturn<boolean>()

/** A slow read must never pull focus away from a teacher who already started another action. */
export function focusCitation(container: HTMLElement | undefined, href: string) {
  if (!container || document.activeElement !== document.body) return
  const link = Array.from(container.querySelectorAll('a')).find((a) => a.getAttribute('href') === href)
  if (link) link.focus()
  else container.focus()
}
