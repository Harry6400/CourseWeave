import { computed, onBeforeUnmount, shallowRef, watch, type ComputedRef } from 'vue'
import type { Index } from '../topology'
import type { meshLayout } from './mesh'
import { nodeSummary } from './units'
import type { Point } from '../layout'

type Mesh = ReturnType<typeof meshLayout>

export function between(previous: Mesh, next: Mesh, t: number): Mesh {
  function blend<T extends Point>(p: T, start?: Point) {
    return start ? { ...p, x: start.x + (p.x - start.x) * t, y: start.y + (p.y - start.y) * t } : p
  }
  const old = new Map(previous.hubs.map(h => [h.unit.id, h]))
  const hubs = next.hubs.map(h => blend(h, old.get(h.unit.id)))
  const nodes = next.nodes.map(p => blend(p, previous.points.get(p.id) ?? old.get(p.group)))
  const points = new Map(nodes.map(p => [p.id, p]))
  const links = next.links.map(l => ({ ...l, a: points.get(l.a.id)!, b: points.get(l.b.id)! }))
  return { ...next, nodes, points, links, hubs }
}

// Animate committed snapshots only. Resizing, hovering and dragging must not replay an addition.
export function useMeshUpdate(index: () => Index, layout: ComputedRef<Mesh>, moving: ComputedRef<boolean>) {
  const added = shallowRef(new Set<number>())
  const notice = shallowRef('')
  const tween = shallowRef<Mesh>()
  let timer: number | undefined
  let frame = 0
  function stop() {
    if (frame) cancelAnimationFrame(frame)
    frame = 0
    tween.value = undefined
  }
  watch([index, layout], ([current, next], [last, old]) => {
    stop()
    if (current === last) return
    const incoming = current.nodes.filter(n => !last.byId.has(n.id))
    const existing = new Set(last.edges.map(e => e.id))
    const links = current.edges.filter(e => !existing.has(e.id)).length
    added.value = new Set(incoming.map(n => n.id))
    const roots = next.hubs.filter(h => h.unit.type === '单元' && added.value.has(h.unit.id))
    const points = incoming.length === 1 ? '新加入 ' + incoming[0].nodeName :
      incoming.length ? '新增 ' + nodeSummary(incoming.length, roots.length) : ''
    notice.value = [points, links ? '新增 ' + links + ' 条关系' : ''].filter(Boolean).join(' · ')
    window.clearTimeout(timer)
    if (!notice.value) return
    timer = window.setTimeout(() => {
      notice.value = ''
      added.value = new Set()
    }, 5200)
    if (!moving.value || next.links.length > 500 || typeof requestAnimationFrame === 'undefined') return
    const start = performance.now()
    const animate = (time: number) => {
      const progress = Math.max(0, time - start) / 500
      if (progress >= 1) return stop()
      tween.value = between(old, next, 1 - (1 - progress) ** 3)
      frame = requestAnimationFrame(animate)
    }
    animate(start)
  })
  watch(moving, stop)
  onBeforeUnmount(() => {
    stop()
    window.clearTimeout(timer)
  })
  return { added, notice, updating: computed(() => !!tween.value), settled: computed(() => tween.value ?? layout.value) }
}
