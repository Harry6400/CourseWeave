import type { TemplateItem } from '../../api/graphAdditions'
import type { KnowledgeGraphData } from '../../api/knowledge'
import { isPrior } from '../topology'

/** Walk only upstream prerequisite edges. Never traverse a conflict or infer equivalence from a name. */
export function missingConcepts(templates: TemplateItem[], reference: KnowledgeGraphData, selected?: number) {
  const items = new Map(templates.map((item) => [item.code, item]))
  const codes = new Map<number, string>()
  for (const node of reference.nodes) {
    const code = node.nodeCode
    if (code && items.get(code)?.name === node.nodeName) codes.set(node.id, code)
  }
  const previous = new Map<string, Set<string>>()
  for (const edge of reference.edges) {
    if (!isPrior(edge)) continue
    const a = codes.get(edge.sourceNodeId),
      b = codes.get(edge.targetNodeId)
    if (!a || !b || a === b) continue
    if (!previous.has(b)) previous.set(b, new Set())
    previous.get(b)!.add(a)
  }
  const gaps = new Map<
    string,
    { item: TemplateItem; targets: Set<string>; depth: number; selected: boolean }
  >()
  for (const target of templates) {
    if (target.status !== 'EXISTING') continue
    const visited = new Set([target.code])
    const stack = [{ code: target.code, depth: 0 }]
    for (let i = 0; i < stack.length; i++) {
      const { code, depth } = stack[i]
      for (const from of previous.get(code) ?? []) {
        if (visited.has(from)) continue
        visited.add(from)
        const item = items.get(from)
        if (item?.status !== 'MISSING') continue
        const row = gaps.get(from) ?? { item, targets: new Set<string>(), depth: Infinity, selected: false }
        row.targets.add(target.name)
        row.depth = Math.min(row.depth, depth + 1)
        if (selected != null && target.existingId === selected) row.selected = true
        gaps.set(from, row)
        stack.push({ code: from, depth: depth + 1 })
      }
    }
  }
  return [...gaps.values()].sort(
    (a, b) =>
      Number(b.selected) - Number(a.selected) ||
      a.depth - b.depth ||
      b.targets.size - a.targets.size ||
      a.item.code.localeCompare(b.item.code),
  )
}
