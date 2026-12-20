import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch, type Ref } from 'vue'
import type { Point } from '../layout'

export type Camera = Point & { scale: number }
export function zoomAround(camera: Camera, pivot: Point, factor: number): Camera {
  const scale = Math.max(0.5, Math.min(2, camera.scale * factor))
  const ratio = scale / camera.scale
  return { scale, x: pivot.x - (pivot.x - camera.x) * ratio, y: pivot.y - (pivot.y - camera.y) * ratio }
}

/** All canvas interactions operate on one transform. Never reposition the course on wheel or resize. */
export function useMeshViewport(stage: Ref<HTMLElement | undefined>, moving: Ref<boolean>, pause: () => void) {
  const width = ref(720), height = ref(386)
  const camera = shallowRef<Camera>({ x: 0, y: 0, scale: 1 })
  const center = computed(() => ({ x: width.value / 2, y: height.value / 2 }))
  const worldStyle = computed(() => {
    const { x, y, scale } = camera.value
    return { transform: 'translate3d(' + x + 'px,' + y + 'px,0) scale(' + scale + ')' }
  })
  const grid = computed(() => {
    const { x, y, scale } = camera.value
    const pitch = 23 * (scale < 0.74 ? scale * 2 : scale)
    return { backgroundPosition: x + 'px ' + y + 'px', backgroundSize: pitch + 'px ' + pitch + 'px' }
  })
  let frame = 0
  let destination: Camera | undefined
  function stop(finish = false) {
    if (frame) cancelAnimationFrame(frame)
    if (finish && destination) camera.value = destination
    frame = 0
    destination = undefined
  }
  function travel(to: Camera, smooth: boolean) {
    stop()
    const before = camera.value
    const distance = Math.hypot(to.x - before.x, to.y - before.y)
    if (!smooth || !moving.value || distance < 2 || typeof requestAnimationFrame === 'undefined') {
      camera.value = to
      return
    }
    destination = to
    const duration = Math.min(570, 290 + distance * 0.28)
    const start = performance.now()
    function advance(time: number) {
      const t = Math.max(0, Math.min(1, (time - start) / duration))
      const k = t * t * (3 - 2 * t)
      camera.value = {
        x: before.x + (to.x - before.x) * k,
        y: before.y + (to.y - before.y) * k,
        scale: before.scale + (to.scale - before.scale) * k,
      }
      if (t < 1) frame = requestAnimationFrame(advance)
      else stop()
    }
    frame = requestAnimationFrame(advance)
  }
  function pointAt(p: Point, smooth = true, scale = camera.value.scale) {
    travel({ x: center.value.x - p.x * scale, y: center.value.y - p.y * scale, scale }, smooth)
  }
  function zoom(factor: number, anchor = center.value) {
    stop()
    pause()
    camera.value = zoomAround(camera.value, anchor, factor)
  }
  function local(e: MouseEvent) {
    const r = stage.value!.getBoundingClientRect()
    return { x: e.clientX - r.left, y: e.clientY - r.top }
  }
  function wheel(e: WheelEvent) {
    if (!e.deltaY) return
    const delta = e.deltaY * (e.deltaMode === 1 ? 16 : e.deltaMode === 2 ? height.value : 1)
    zoom(Math.exp(-Math.max(-160, Math.min(160, delta)) * 0.0018), local(e))
  }
  const dragging = ref(false)
  const pointers = new Map<number, Point>()
  let travelled = false
  function gesture() {
    const [a, b] = pointers.values()
    if (!b) return { ...a, span: 0 }
    return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, span: Math.hypot(a.x - b.x, a.y - b.y) }
  }
  function down(e: PointerEvent) {
    if (e.button !== 0 || pointers.size >= 2) return
    stop()
    pause()
    if (!pointers.size) travelled = false
    const target = (e.target as Element).closest('button') ?? stage.value!
    target.setPointerCapture?.(e.pointerId)
    pointers.set(e.pointerId, local(e))
    if (pointers.size === 2) travelled = true
  }
  function move(e: PointerEvent) {
    const start = pointers.get(e.pointerId)
    if (!start) return
    const p = local(e)
    if (!travelled && Math.hypot(p.x - start.x, p.y - start.y) < 4) return
    travelled = dragging.value = true
    const before = gesture()
    pointers.set(e.pointerId, p)
    const after = gesture()
    const next = before.span ? zoomAround(camera.value, before, after.span / before.span) : camera.value
    camera.value = { ...next, x: next.x + after.x - before.x, y: next.y + after.y - before.y }
  }
  function release(e: PointerEvent) {
    pointers.delete(e.pointerId)
    if (!pointers.size) dragging.value = false
  }
  function suppressClick(e: MouseEvent) {
    if (travelled && e.detail) {
      e.stopPropagation()
      e.preventDefault()
      travelled = false
    }
  }
  let observer: ResizeObserver | undefined
  watch(moving, on => { if (!on) stop(true) })
  onMounted(() => {
    observer = new ResizeObserver(([entry]) => {
      const r = entry.contentRect
      if (!r.width || !r.height || (r.width === width.value && r.height === height.value)) return
      const dx = (r.width - width.value) / 2, dy = (r.height - height.value) / 2
      width.value = r.width
      height.value = r.height
      const c = camera.value
      camera.value = { ...c, x: c.x + dx, y: c.y + dy }
      if (destination) travel({ ...destination, x: destination.x + dx, y: destination.y + dy }, true)
    })
    if (stage.value) observer.observe(stage.value)
  })
  onBeforeUnmount(() => {
    observer?.disconnect()
    stop()
  })
  return { width, height, camera, worldStyle, grid, dragging, pointAt, zoom, wheel, down, move, release, suppressClick }
}
