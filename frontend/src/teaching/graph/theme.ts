import { type Node, tier, type Edge, kind } from './topology'
import { starLines } from './atlas/lessonStars'
import { bounds, wire, card, smallCard, type Point } from './layout'

export const tones = [
  { ink: '#167b72', soft: '#d9f5ed' },
  { ink: '#3870cc', soft: '#e5eeff' },
  { ink: '#8656c5', soft: '#f0e7ff' },
  { ink: '#b56b19', soft: '#fff0d7' },
]
export function nodeIcon(n: Node) {
  const name = n.nodeName
  if (/连接|合并|merge/i.test(name))
    return 'M5 5h5a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3ZM14 5h5a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3h-5a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3Z'
  if (/文件|读取|写入/.test(name)) return 'M5 3h9l5 5v13H5ZM14 3v6h5M8 13h8M8 17h5'
  if (/条件|过滤|筛选/.test(name)) return 'M3 4h18l-7 9v5l-4 2v-7Z'
  if (/校验|验证|测试/.test(name)) return 'M12 2 4 5v6c0 6 8 11 8 11s8-5 8-11V5ZM8 11l3 3 5-5'
  if (/列表|字典|分组/.test(name)) return 'M4 5h2v2H4ZM4 11h2v2H4ZM4 17h2v2H4ZM10 6h10M10 12h10M10 18h10'
  if (/数据框|表格|数组/.test(name)) return 'M3 4h18v16H3ZM3 9h18M3 14h18M9 9v11M15 9v11'
  if (/缺失|异常/.test(name)) return 'M12 3 2 20h20ZM12 9v4M12 16v.2'
  if (/去重|复制/.test(name)) return 'M9 9h11v11H9ZM15 6V4H4v11h2'
  return [
    'M8 6 2 12l6 6M16 6l6 6-6 6M14 3l-4 18',
    'M12 3 2 8l10 5 10-5ZM2 12l10 5 10-5M2 16l10 5 10-5',
    'M4 4h6v6H4ZM14 4h6v6h-6ZM4 14h6v6H4ZM14 17h6M17 14v6',
    'M3 3v18h18M8 16v-5M13 16V6M18 16V9',
  ][tier(n)]
}
export const edgeInk: Record<string, string> = {
  PREREQUISITE: '#589c96',
  CONTAINS: '#6392d9',
  RELATED: '#a295ca',
  EXPLAINS: '#d1a45a',
  APPLIES_TO: '#c57995',
}
export const dash = (type: string) =>
  (({ RELATED: '5 5', EXPLAINS: '2 4', APPLIES_TO: '7 3 2 3' }) as Record<string, string>)[type]
export function lines(edges: Edge[], points: Map<number, Point>, vertical = false, box = vertical ? smallCard : card) {
  const counts = new Map<string, number>()
  return edges.flatMap((e) => {
    const from = points.get(e.sourceNodeId),
      to = points.get(e.targetNodeId)
    if (!from || !to) return []
    const key = [e.sourceNodeId, e.targetNodeId].sort().join(':')
    const n = counts.get(key) ?? 0
    counts.set(key, n + 1)
    return [{ e, type: kind(e), d: wire(from, to, n % 2 === 1 ? -(n + 1) * 13 : n * 13, vertical, box) }]
  })
}

// Only displayed titles and relationship geometry enter the standalone image.
export function vector(nodes: Node[], edges: Edge[], points: Map<number, Point>, vertical = false, box = vertical ? smallCard : card, stars = false) {
  const r = bounds(points, box)
  const titleLimit = Math.floor((box.w - 12) / 13)
  const esc = (s: string) => s.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
  const parts = [
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="' +
      [r.x - 72, r.y - 64, r.width + 144, r.height + 128].join(' ') +
      '">',
    '<defs><marker id="end" orient="auto" markerWidth="7" markerHeight="7" refX="6" refY="3"><path d="M0 0L6 3L0 6Z" fill="#587c83"/></marker></defs>',
    '<rect x="' +
      (r.x - 72) +
      '" y="' +
      (r.y - 64) +
      '" width="' +
      (r.width + 144) +
      '" height="' +
      (r.height + 128) +
      '" fill="#f6fafb"/>',
  ]
  for (const { d, type } of stars ? starLines(edges, points) : lines(edges, points, vertical, box)) {
    parts.push(
      '<path d="' +
        d +
        '" fill="none" stroke="' +
        (edgeInk[type] || '#74949a') +
        '" stroke-width="1.8" stroke-dasharray="' +
        (dash(type) || 'none') +
        '"' +
        (type === 'RELATED' ? '' : ' marker-end="url(#end)"') +
        '/>',
    )
  }
  for (const n of nodes) {
    const p = points.get(n.id)!
    const title = Array.from(n.nodeName)
    if (stars) {
      const ink = tones[tier(n)].ink
      const caption = esc(title.length > titleLimit ? title.slice(0, titleLimit - 1).join('') + '…' : n.nodeName)
      parts.push(
        `<g transform="translate(${p.x} ${p.y})"><title>${esc(n.nodeName)}</title>` +
        `<circle r="20" fill="white" stroke="${ink}"/><path d="${nodeIcon(n)}" transform="translate(-12 -12)" fill="none" stroke="${ink}" stroke-width="1.8"/>` +
        `<text y="37" text-anchor="middle" font-family="sans-serif" font-size="14" fill="#182f40" stroke="#f6fafb" stroke-width="4" paint-order="stroke">${caption}</text></g>`,
      )
      continue
    }
    parts.push(
      '<g transform="translate(' +
        p.x +
        ' ' +
        p.y +
        ')"><title>' +
        esc(n.nodeName) +
        '</title><rect x="' +
        -box.w / 2 +
        '" y="' +
        -box.h / 2 +
        '" width="' +
        box.w +
        '" height="' +
        box.h +
        '" rx="11" fill="white" stroke="' +
        tones[tier(n)].ink +
        '"/><text y="5" text-anchor="middle" font-family="sans-serif" font-size="13" fill="#182f40">' +
        esc(title.length > titleLimit ? title.slice(0, titleLimit - 1).join('') + '…' : n.nodeName) +
        '</text></g>',
    )
  }
  return parts.join('') + '</svg>'
}
