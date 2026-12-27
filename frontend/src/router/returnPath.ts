import type { Router } from 'vue-router'

// Resume only pages registered by this build. Never treat an arbitrary URL as a login destination.
export function teacherReturnPath(router: Router, value: unknown) {
  if (typeof value !== 'string' || !value.startsWith('/teacher/') || value.includes('\\')) return
  const destination = router.resolve(value)
  if (destination.matched[0]?.path === '/teacher' && destination.name) return destination.fullPath
}
