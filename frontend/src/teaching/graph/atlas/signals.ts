import type { Route } from './routes'

type Source = {
  id: number
  prior: boolean
  hot: boolean
  front: boolean
  suggested: boolean
  one: boolean
  a: { id: number; group: number }
  b: { group: number }
  curve: Route
}

export function signalRoutes(edges: Source[], focus: number | undefined, tracing: boolean, reverse: boolean) {
  // Reserve capacity outside the active node, even for an introductory topic with many dependants.
  const candidates = edges.filter(e => e.prior && (!tracing || e.front) && e.curve.span > 1)
  const jitter = (e: Source) => Math.abs((e.id * 0.61803399) % 1)
  const rank = (e: Source) => (e.suggested ? 8 : e.one ? 5 : e.hot ? 3 : 0) +
    (e.a.group !== e.b.group ? 1 : 0) + jitter(e)
  candidates.sort((a, b) => rank(b) - rank(a))
  const seen = new Set<number>()
  const background = candidates.filter(e => {
    if (seen.has(e.a.group)) return false
    seen.add(e.a.group)
    return true
  })
  const chosen = new Set([...candidates.slice(0, 8), ...background, ...candidates])
  return Array.from(chosen).slice(0, 36).map(e => {
    const speed = (e.hot ? 100 : 75) + 30 * jitter(e)
    const duration = Math.max(0.78, e.curve.span / speed)
    const period = duration + (e.hot ? 0.34 : 0.85) + jitter(e)
    return {
      id: e.id, curve: e.curve, hot: e.hot, reverse, duration, period,
      offset: period * Math.abs((e.id * 0.41421356) % 1),
      incoming: e.one && !tracing && e.a.id !== focus,
    }
  })
}
export type Signal = ReturnType<typeof signalRoutes>[number]
