import type { KnowledgeGraphData } from '../../src/teaching/api/knowledge'
import type { AdditionPreview } from '../../src/teaching/api/graphAdditions'

// Read-only comparison for the two shipped examples. No authorization, fingerprint or writes.
export function sampleAdditions(
  old: KnowledgeGraphData,
  graph: KnowledgeGraphData,
  codes: string[],
): AdditionPreview {
  const names = new Map(graph.nodes.map((n) => [n.id, n.nodeCode!]))
  const current = new Map(old.nodes.map((n) => [n.nodeCode!, n.id]))
  const items: AdditionPreview['items'] = graph.nodes.map((n) => ({
    code: n.nodeCode!,
    name: n.nodeName,
    description: n.description!,
    difficulty: n.difficulty!,
    parentCode: n.parentId ? names.get(n.parentId)! : null,
    status: current.has(n.nodeCode!) ? 'EXISTING' : 'MISSING',
    reason: '',
    existingId: current.get(n.nodeCode!) ?? null,
  }))
  const selected = new Set(codes)
  const requiredCodes: string[] = []
  for (const item of items) {
    if (
      !selected.has(item.code) ||
      !item.parentCode ||
      selected.has(item.parentCode) ||
      current.has(item.parentCode)
    )
      continue
    selected.add(item.parentCode)
    requiredCodes.push(item.parentCode)
  }
  const links: AdditionPreview['links'] = []
  const blocked: AdditionPreview['blocked'] = []
  for (const e of graph.edges) {
    const sourceCode = names.get(e.sourceNodeId)!,
      targetCode = names.get(e.targetNodeId)!
    if (
      !(selected.has(sourceCode) || selected.has(targetCode)) ||
      ![sourceCode, targetCode].every((c) => current.has(c) || selected.has(c))
    )
      continue
    const link = { sourceCode, targetCode, relationType: e.relationType }
    if (link.relationType === 'CONTAINS' && current.has(targetCode))
      blocked.push({ ...link, reason: '保留原上级' })
    else links.push(link)
  }
  return {
    courseId: 91,
    graphVersion: 3,
    fingerprint: 'read-only-sample',
    items,
    requiredCodes,
    addedCodes: [...selected],
    links,
    blocked,
  }
}
