import type { Index } from '../topology'
import { unitOrder, type Partition } from './units'
import { meshLayout } from './mesh'

type Mesh = ReturnType<typeof meshLayout>

// Account for Chinese glyphs and wider Latin capitals. Very long names wrap inside their own space.
export function captionSize(text: string) {
  const length = Array.from(text).reduce((sum, c) => sum + (c.charCodeAt(0) > 255 ? 14 : 9), 0)
  const width = Math.min(174, Math.max(62, length + 16))
  const rows = Math.max(1, Math.ceil(length / (width - 16)))
  return { width, height: 20 * rows + 4 }
}

// The icon and the two lines of unit text form a single obstacle for both layout and routing.
export function unitSize(title: string) {
  const box = captionSize(title)
  return { width: Math.max(154, box.width + 49), height: box.height + 38 }
}

// Work in course coordinates. A bigger window reveals more neighbours without moving the points.
// The compact spring mesh supplies a stable starting order, then relax the entire labelled footprint.
export function namedLayout(index: Index, parts: Partition, previous?: Mesh, focus?: number) {
  const columns = Math.max(2, Math.round(Math.sqrt(parts.units.length * 1.4)))
  const w = columns * 185
  const h = Math.max(330, Math.ceil(parts.units.length / columns) * 148)
  const mesh = meshLayout(index, parts, w, h, focus, previous?.slots)
  const sx = 2.85, sy = 2.6, padding = 185
  // Give a small, complete unit a consistent clockwise reading order. The anchor positions
  // are computed on graph changes only. Changing focus never rearranges the visible points.
  const ordered = new Set<number>()
  for (const hub of mesh.hubs) {
    const u = hub.unit
    if (u.type !== '单元' || u.members.length < 4 || u.members.length > 13 || mesh.omitted.has(u.id)) continue
    const ids = unitOrder(index, u.id)
    if (ids.length !== u.members.length - 1) continue
    ids.forEach((id, i) => {
      const p = mesh.points.get(id)
      if (!p || p.group !== u.id) return
      const angle = Math.PI * (-0.75 + 2 * i / ids.length)
      p.x = hub.x + Math.cos(angle) * (205 / sx)
      p.y = hub.y + Math.sin(angle) * (148 / sy)
      ordered.add(id)
    })
  }
  const items = [
    ...mesh.hubs.map(p => ({ p, title: p.unit.label, hub: true })),
    ...mesh.nodes.map(p => ({ p, title: p.node.nodeName, hub: false })),
  ].map(({ p, title, hub }) => {
    const box = hub ? unitSize(title) : captionSize(title)
    p.x = p.x * sx + padding
    p.y = p.y * sy + padding
    const stiffness = hub ? 0.15 : 'id' in p && ordered.has(p.id) ? 0.14 : 0.032
    // A selected dot extends 18px above its anchor and its name starts 25px below.
    const h = box.height + (hub ? 0 : 43)
    return { p, stiffness, w: box.width, h, offset: hub ? 0 : h / 2 - 18, x: p.x, y: p.y }
  })
  // Shorten bridges so related topics sit on the facing sides of their units.
  const springs = mesh.links.slice(0, 900)
  for (let turn = 0; turn < 52; turn++) {
    if (turn < 32) {
      const heat = (32 - turn) / 32
      for (const { a, b, inside, prior } of springs) {
        const dx = b.x - a.x, dy = b.y - a.y
        const span = Math.hypot(dx, dy)
        const k = heat * (prior ? 0.02 : 0.009) * (inside ? 1 : Math.min(310 / (span || 1), 1)) *
          Math.max(0, 1 - 148 / (span || 1))
        a.x += dx * k
        b.x -= dx * k
        a.y += dy * k
        b.y -= dy * k
      }
      for (const a of items) {
        const spring = heat * a.stiffness
        a.p.x += (a.x - a.p.x) * spring
        a.p.y += (a.y - a.p.y) * spring
      }
    }
    for (let i = 0; i < items.length; i++) {
      const a = items[i]
      for (let j = 0; j < i; j++) {
        const b = items[j]
        const dx = a.p.x - b.p.x, dy = a.p.y + a.offset - b.p.y - b.offset
        const rx = (a.w + b.w) / 2 + 47
        const ry = (a.h + b.h) / 2 + 46
        if (Math.abs(dx) >= rx || Math.abs(dy) >= ry) continue
        // Elliptic repulsion leaves the corners of long titles exposed. Finish with the
        // smaller translation needed to separate the actual caption rectangles.
        if (turn >= 40) {
          const left = (a.w + b.w) / 2 + 9 - Math.abs(dx)
          const top = (a.h + b.h) / 2 + 9 - Math.abs(dy)
          if (left <= 0 || top <= 0) continue
          const x = left < top ? Math.sign(dx || 1) * left * 0.51 : 0
          const y = left < top ? 0 : Math.sign(dy || 1) * top * 0.51
          a.p.x += x
          a.p.y += y
          b.p.x -= x
          b.p.y -= y
          continue
        }
        const d = Math.hypot(dx / rx, dy / ry)
        if (d >= 1) continue
        const shift = 0.52 * (1 - d) / (d || 1)
        const x = d ? dx * shift : 18, y = dy * shift
        a.p.x += x
        a.p.y += y
        b.p.x -= x
        b.p.y -= y
      }
    }
  }
  mesh.height = Math.ceil(Math.max(h * sy, ...items.map(({ p, h }) => p.y + h)) + padding)
  mesh.slotWidth *= sx
  const width = Math.ceil(Math.max(w * sx, ...items.map(({ p }) => p.x)) + padding)
  return { ...mesh, width }
}
