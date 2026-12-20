import { computed, onUnmounted, shallowRef, watch, type ComputedRef } from 'vue'
import type { meshLayout } from './mesh'

type Mesh = ReturnType<typeof meshLayout>
type Shift = { unit: number; x: number; y: number }

// Pull a unit and its satellites without changing the graph or re-running the solver on every frame.
export function offsetMesh(source: Mesh, move: Shift, width: number) {
  const hubs = source.hubs.map((h) => {
    if (h.unit.id !== move.unit) return h
    return { ...h, x: h.x + move.x, y: h.y + move.y }
  })
  const nodes = source.nodes.map((p) => {
    if (p.group !== move.unit) return p
    return {
      ...p,
      x: Math.min(width - 12, Math.max(12, p.x + move.x * 0.88)),
      y: Math.min(source.height - 12, Math.max(12, p.y + move.y * 0.88)),
    }
  })
  const points = new Map(nodes.map((p) => [p.id, p]))
  const links = source.links.map((l) => ({ ...l, a: points.get(l.a.id)!, b: points.get(l.b.id)! }))
  return { ...source, hubs, nodes, points, links }
}

export function useMeshDrag(
  layout: ComputedRef<Mesh>,
  width: { value: number },
  moving: ComputedRef<boolean>,
  zoom?: ComputedRef<number>,
) {
  const motion = shallowRef<Shift>()
  const geometry = computed(() =>
    motion.value ? offsetMesh(layout.value, motion.value, width.value) : layout.value,
  )
  let pointer: { id: number; unit: number; x: number; y: number } | undefined
  let frame = 0
  let block = false
  function reset() {
    if (frame) cancelAnimationFrame(frame)
    pointer = undefined
    motion.value = undefined
    frame = 0
  }
  function grab(e: PointerEvent, unit: number) {
    if (e.button !== 0 || e.pointerType === 'touch' || pointer) return
    reset()
    block = false
    pointer = { id: e.pointerId, unit, x: e.clientX, y: e.clientY }
    ;(e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId)
  }
  function drag(e: PointerEvent) {
    if (!pointer || pointer.id !== e.pointerId) return
    const { unit } = pointer
    const hub = layout.value.hubs.find((h) => h.unit.id === unit)!
    const scale = zoom?.value ?? 1
    const x = (e.clientX - pointer.x) / scale,
      y = (e.clientY - pointer.y) / scale
    if (!block && Math.hypot(x, y) < 5) return
    block = true
    motion.value = {
      unit,
      x: Math.max(60 - hub.x, Math.min(width.value - 60 - hub.x, x)),
      y: Math.max(34 - hub.y, Math.min(layout.value.height - 54 - hub.y, y)),
    }
  }
  function release(e: PointerEvent) {
    if (!pointer || pointer.id !== e.pointerId) return
    pointer = undefined
    const last = motion.value
    if (!last || !moving.value) return reset()
    const start = performance.now()
    // Critically damped return keeps tight clusters from overshooting into their neighbours.
    function settle(t: number) {
      if (!last || !moving.value || t - start > 500) return reset()
      const u = Math.max(0, t - start) * 0.018
      const factor = (1 + u) * Math.exp(-u)
      motion.value = { unit: last.unit, x: last.x * factor, y: last.y * factor }
      frame = requestAnimationFrame(settle)
    }
    frame = requestAnimationFrame(settle)
  }
  function wasDragged(e: MouseEvent) {
    const moved = block && e.detail !== 0
    block = false
    return moved
  }
  watch(layout, reset)
  onUnmounted(reset)
  return { geometry, grab, drag, release, wasDragged }
}
