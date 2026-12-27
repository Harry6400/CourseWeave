import type { GraphPreview, GraphSelection } from '../api/knowledge'

export const relationLabels = { CONTAINS: '包含', PREREQUISITE: '先于', RELATED: '关联', EXPLAINS: '解释', APPLIES_TO: '应用' }

export function reviewIndex(preview: GraphPreview) {
  const { nodes, edges } = preview.draft
  const byCode = new Map(nodes.map((n) => [n.code, n]))
  const reused = new Set(preview.reused)
  const existing = new Set(preview.existingEdgeIndexes)
  const descendants = new Map<string, string[]>()
  for (const { code, parentCode } of nodes) {
    if (parentCode) {
      if (!descendants.has(parentCode)) descendants.set(parentCode, [])
      descendants.get(parentCode)!.push(code)
    }
  }
  const evidence = new Map(preview.localReview?.matches.map((item) => [item.code, item]))
  const points = nodes.map((n) => ({
    ...n,
    reused: reused.has(n.code),
    basis: evidence.get(n.code),
    parent: byCode.get(n.parentCode ?? '')?.name,
    text: [n.code, n.name, n.description, n.location, n.quote, n.difficulty].join(' ').toLowerCase(),
  }))
  const relations = edges.map((e, index) => {
    const source = byCode.get(e.sourceCode)
    const target = byCode.get(e.targetCode)
    return {
      ...e,
      index,
      basis: preview.localReview?.links[index],
      reused: existing.has(index),
      source: source?.name,
      target: target?.name,
      required: e.relationType === 'CONTAINS' && target?.parentCode === e.sourceCode,
      text: [source?.name, target?.name, e.sourceCode, e.targetCode, relationLabels[e.relationType]]
        .join(' ')
        .toLowerCase(),
    }
  })
  return { byCode, descendants, points, relations }
}

export function allCandidates(preview: GraphPreview): GraphSelection {
  return {
    nodeCodes: preview.draft.nodes.map((n) => n.code),
    edgeIndexes: preview.draft.edges.map((_, i) => i),
  }
}

export function initialSelection(preview: GraphPreview): GraphSelection {
  const selection = allCandidates(preview)
  const existing = new Set(preview.existingEdgeIndexes)
  // An ordering inferred from slides is not necessarily a learning prerequisite.
  if (!preview.localReview) {
    selection.edgeIndexes = selection.edgeIndexes.filter(i =>
      existing.has(i) || preview.draft.edges[i]?.relationType !== 'PREREQUISITE')
    return selection
  }
  const reasons = preview.localReview.links
  selection.edgeIndexes = selection.edgeIndexes.filter((i) => existing.has(i) || reasons[i]?.kind === 'FLOW')
  return selection
}

export function importCounts(preview: GraphPreview, selection: GraphSelection) {
  const reused = new Set(preview.reused)
  const existing = new Set(preview.existingEdgeIndexes)
  const reusedNodes = selection.nodeCodes.filter((c) => reused.has(c)).length
  const reusedEdges = selection.edgeIndexes.filter((i) => existing.has(i)).length
  return {
    reusedNodes,
    reusedEdges,
    newNodes: selection.nodeCodes.length - reusedNodes,
    newEdges: selection.edgeIndexes.length - reusedEdges,
  }
}

// Recalculate structural links from parentCode. Optional edges never come back silently.
export function changeSelection(
  graph: ReturnType<typeof reviewIndex>,
  current: GraphSelection,
  kind: 'points' | 'relations',
  ids: (string | number)[],
  checked: boolean,
): GraphSelection {
  const codes = new Set(current.nodeCodes)
  const edges = new Set(current.edgeIndexes)
  const queue: string[] = []
  for (const id of ids) {
    if (kind === 'points') queue.push(String(id))
    else {
      const edge = graph.relations[Number(id)]
      if (edge.required) continue
      if (checked) {
        edges.add(edge.index)
        queue.push(edge.sourceCode, edge.targetCode)
      } else edges.delete(edge.index)
    }
  }
  while (queue.length) {
    const code = queue.pop()!
    if (checked) {
      if (codes.has(code)) continue
      codes.add(code)
      const parent = graph.byCode.get(code)?.parentCode
      if (parent) queue.push(parent)
    } else if (codes.delete(code)) queue.push(...(graph.descendants.get(code) ?? []))
  }
  return {
    nodeCodes: graph.points.filter((n) => codes.has(n.code)).map((n) => n.code),
    edgeIndexes: graph.relations
      .filter((e) => codes.has(e.sourceCode) && codes.has(e.targetCode) && (e.required || edges.has(e.index)))
      .map((e) => e.index),
  }
}
