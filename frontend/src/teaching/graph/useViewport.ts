import { computed, onMounted, onUnmounted, ref, shallowRef, watch, type Ref } from 'vue'
import { bounds, layout, neighbourhoodLayout, smallCard, portraitCard, card, type Point } from './layout'
import { lessonStars, starBox } from './atlas/lessonStars'
import type { Edge, Node } from './topology'

type Frame = { nodes: Node[]; edges: Edge[]; storageKey: string; focal?: number; active?: number; graphVersion?: number }
type Coords = Map<number, Point>
export const minZoom = 0.25
export const maxZoom = 2
const clamp = (n: number, l: number, r: number) => Math.max(l, Math.min(n, r))
function loadPositions(key: string): Coords {
  if (!key) return new Map()
  try {
    const positions = new Map<number, Point>(JSON.parse(localStorage.getItem(key) || '[]'))
    for (const [id, p] of positions)
      if (
        !Number.isInteger(id) ||
        !Number.isFinite(p?.x) ||
        !Number.isFinite(p?.y) ||
        Math.abs(p.x) > 1e6 ||
        Math.abs(p.y) > 1e6
      )
        return new Map()
    return positions
  } catch {
    return new Map()
  }
}
export function useViewport(frame: Frame, host: Ref<HTMLElement | undefined>, choose: (id: number) => void, stars?: Ref<boolean>) {
  const size = ref({ width: 0, height: 0 }),
    scale = ref(1),
    offset = ref<Point>({ x: 0, y: 0 })
  const points = shallowRef<Coords>(new Map())
  const undo = shallowRef<Coords[]>([]),
    redo = shallowRef<Coords[]>([])
  // Keep the teacher's positions separate for each geometry. Turning the map is reversible.
  const preferred = ref<'auto' | 'vertical' | 'horizontal'>('auto')
  const vertical = computed(() => preferred.value === 'auto'
    ? size.value.width > 0 && size.value.width < 690
    : preferred.value === 'vertical')
  const compact = computed(() => vertical.value && size.value.width < 490)
  const box = computed(() => stars?.value ? starBox : !vertical.value ? card : compact.value ? smallCard : portraitCard)
  const cacheKey = computed(() => frame.storageKey &&
    frame.storageKey + (stars?.value ? '.stars' : '') + (compact.value ? '.narrow' : vertical.value ? '.portrait' : ''))
  const region = computed(() => bounds(points.value, box.value))
  const moving = ref<number>()
  const saved = ref<boolean>()
  let observer: ResizeObserver | undefined
  let drag:
    | { id?: number; start: Point; origin: Point; pointer: number; before: Coords; moved: boolean }
    | undefined
  const worldStyle = computed(() => ({
    transform: 'translate(' + offset.value.x + 'px,' + offset.value.y + 'px) scale(' + scale.value + ')',
  }))
  function center(p: Point) {
    offset.value = { x: size.value.width / 2 - scale.value * p.x, y: size.value.height / 2 - scale.value * p.y }
  }
  // "Fit" is explicit. At initial display keep labels readable on long prerequisite chains.
  function fit(readable = false) {
    const { width, height } = size.value
    if (!width || !height) return
    const r = region.value
    scale.value = clamp(
      Math.min((width - (compact.value ? 14 : 36)) / r.width, (height - 100) / r.height),
      minZoom,
      1.24,
    )
    center({ x: r.x + r.width / 2, y: r.y + r.height / 2 })
    const lower = stars?.value ? 0.76 : compact.value ? 0.88 : 0.83
    if (readable && scale.value < lower) {
      const node = frame.active != null ? points.value.get(frame.active) : undefined
      scale.value = lower
      focusInside(node ?? {x:r.x+r.width/2, y:r.y+r.height/2})
    }
  }
  function focusInside(target: Point) {
    const r = region.value
    const { width, height } = size.value
    // Do not centre an endpoint on a mostly empty half-screen.
    function anchor(value:number, start:number, length:number, available:number) {
      const half = Math.max(0, available) / (2 * scale.value)
      return length <= half*2 ? start + length/2 : clamp(value,start+half,start+length-half)
    }
    center({
      x:anchor(target.x,r.x,r.width,width-36),
      y:anchor(target.y,r.y,r.height,height-112),
    })
  }
  function locate(id: number) {
    const target = points.value.get(id)
    if (!target) return
    scale.value = Math.max(scale.value, 1)
    focusInside(target)
  }
  function zoom(change: number, anchor: Point = { x: size.value.width / 2, y: size.value.height / 2 }) {
    const value = clamp(scale.value * change, minZoom, maxZoom)
    const ratio = value / scale.value
    offset.value = {
      x: anchor.x - (anchor.x - offset.value.x) * ratio,
      y: anchor.y - (anchor.y - offset.value.y) * ratio,
    }
    scale.value = value
  }
  function wheel(e: WheelEvent) {
    if (!host.value || !e.deltaY) return
    const rect = host.value.getBoundingClientRect()
    zoom(Math.exp(-clamp(e.deltaY, -160, 160) * 0.0017), { x: e.clientX - rect.left, y: e.clientY - rect.top })
  }
  function persist() {
    saved.value = undefined
    if (!frame.storageKey) return
    try {
      localStorage.setItem(cacheKey.value, JSON.stringify([...points.value]))
      saved.value = true
    } catch {
      saved.value = false
    }
  }
  function record(before: Coords) {
    undo.value = [...undo.value.slice(-29), before]
    redo.value = []
    persist()
  }
  function history(back: boolean) {
    const stack = back ? undo : redo,
      other = back ? redo : undo
    if (drag || !stack.value.length) return
    other.value = [...other.value, points.value]
    points.value = stack.value.at(-1)!
    stack.value = stack.value.slice(0, -1)
    persist()
  }
  function arranged() {
    if (stars?.value) return lessonStars(frame.nodes, frame.edges, vertical.value)
    if (frame.focal != null) {
      const points = neighbourhoodLayout(frame.nodes, frame.edges, frame.focal, box.value)
      if (points) return points
    }
    return layout(frame.nodes, frame.edges, vertical.value, box.value)
  }
  function arrange() {
    const previous = points.value
    points.value = arranged()
    record(previous)
    fit(true)
  }
  function place(id: number, e: MouseEvent) {
    if (!host.value || drag || !points.value.has(id)) return
    const rect = host.value.getBoundingClientRect()
    const x = (e.clientX - rect.left - offset.value.x) / scale.value
    const y = (e.clientY - rect.top - offset.value.y) / scale.value
    const previous = points.value
    points.value = new Map(previous).set(id, { x, y })
    record(previous)
  }
  function down(e: PointerEvent, id?: number) {
    if (e.button !== 0 || drag || !host.value) return
    if (e.pointerType === 'mouse') e.preventDefault()
    const origin = id == null ? offset.value : points.value.get(id)
    if (!origin) return
    drag = {
      id,
      pointer: e.pointerId,
      start: { x: e.clientX, y: e.clientY },
      origin,
      before: points.value,
      moved: false,
    }
    host.value.setPointerCapture(e.pointerId)
  }
  function move(e: PointerEvent) {
    if (!drag || drag.pointer !== e.pointerId) return
    const dx = e.clientX - drag.start.x,
      dy = e.clientY - drag.start.y
    if (!drag.moved && Math.abs(dx) + Math.abs(dy) < 4) return
    drag.moved = true
    const { id, origin } = drag
    moving.value = id ?? 0
    if (id == null) offset.value = { x: origin.x + dx, y: origin.y + dy }
    else
      points.value = new Map(points.value).set(id, {
        x: origin.x + dx / scale.value,
        y: origin.y + dy / scale.value,
      })
  }
  function end(e: PointerEvent, cancel = false) {
    if (!drag || drag.pointer !== e.pointerId) return
    const { id, before, moved } = drag
    drag = undefined
    moving.value = undefined
    if (cancel) {
      points.value = before
      return
    }
    if (id != null) {
      if (moved) record(before)
      else choose(id)
    }
  }
  function key(e: KeyboardEvent, id?: number) {
    if (e.key === '+' || e.key === '=') zoom(1.2)
    else if (e.key === '-') zoom(1 / 1.2)
    else if (e.key === '0') fit()
    else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') history(!e.shiftKey)
    else {
      const shift: Record<string, number[]> = {
        ArrowDown: [0, 1],
        ArrowUp: [0, -1],
        ArrowRight: [1, 0],
        ArrowLeft: [-1, 0],
      }
      if (!shift[e.key]) return
      const [dx, dy] = shift[e.key]
      if (id != null && e.shiftKey) {
        const p = points.value.get(id)!
        const previous = points.value
        points.value = new Map(previous).set(id, { x: p.x + dx * 12, y: p.y + dy * 12 })
        record(previous)
      } else offset.value = { x: offset.value.x - dx * 48, y: offset.value.y - dy * 48 }
    }
    e.preventDefault()
  }
  watch(
    [() => frame.nodes, () => frame.edges, () => frame.focal, cacheKey, box, vertical, () => frame.graphVersion],
    ([nodes, , focal, key, shape, axis, version], [oldNodes, , oldFocal, oldKey, oldShape, oldAxis, oldVersion]) => {
      // Re-anchor an existing topic on screen on a new snapshot. A lens or layout change still fits.
      const id = frame.active
      const anchor = id != null && version != null && oldVersion != null && version !== oldVersion &&
        nodes[0]?.courseId === oldNodes?.[0]?.courseId && focal === oldFocal &&
        key === oldKey && shape === oldShape && axis === oldAxis ? points.value.get(id) : undefined
      drag = undefined
      moving.value = undefined
      undo.value = []
      redo.value = []
      const cached = loadPositions(cacheKey.value)
      const next = arranged()
      if (cached.size === next.size && [...next.keys()].every((k) => cached.has(k))) points.value = cached
      else points.value = next
      saved.value = undefined
      const target = id != null ? points.value.get(id) : undefined
      if (anchor && target) {
        offset.value = {
          x: offset.value.x + (anchor.x - target.x) * scale.value,
          y: offset.value.y + (anchor.y - target.y) * scale.value,
        }
      } else fit(true)
    },
    { immediate: true },
  )
  onMounted(() => {
    if (!host.value) return
    observer = new ResizeObserver(([entry]) => {
      size.value = { width: entry.contentRect.width, height: entry.contentRect.height }
      fit(true)
    })
    observer.observe(host.value)
  })
  onUnmounted(() => observer?.disconnect())
  return {
    preferred,
    vertical,
    compact,
    box,
    size,
    scale,
    offset,
    region,
    points,
    undo,
    redo,
    moving,
    saved,
    worldStyle,
    center,
    fit,
    locate,
    zoom,
    wheel,
    history,
    arrange,
    place,
    down,
    move,
    end,
    key,
  }
}
