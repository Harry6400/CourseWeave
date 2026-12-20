import request from '../../api/request'

export interface KnowledgeNodeRecord {
  id: number
  courseId: number
  catalogNodeId?: number | null
  nodeName: string
  nodeCode?: string
  description?: string
  difficulty?: string
  level: number
  parentId?: number | null
  sourceType?: string
  sourceLocation?: string
  sourceQuote?: string
  status?: string
}

export interface KnowledgeEdgeRecord {
  id: number
  sourceNodeId: number
  targetNodeId: number
  relationType: string
  weight?: number
  sourceType?: string
}

export interface KnowledgeGraphData {
  courseId: number
  graphVersion: number
  nodes: KnowledgeNodeRecord[]
  edges: KnowledgeEdgeRecord[]
}

export interface AiKnowledgeGraphDraftNode {
  name: string
  code: string
  description: string
  difficulty: '入门' | '基础' | '进阶' | '综合'
  level: number
  parentCode?: string | null
  location: string
  quote: string
}

export interface AiKnowledgeGraphDraftEdge {
  sourceCode: string
  targetCode: string
  relationType: 'CONTAINS' | 'PREREQUISITE' | 'RELATED' | 'EXPLAINS' | 'APPLIES_TO'
  weight?: number
}

export interface AiKnowledgeGraphDraft {
  nodes: AiKnowledgeGraphDraftNode[]
  edges: AiKnowledgeGraphDraftEdge[]
}

export function getKnowledgeGraph(courseId: number, signal?: AbortSignal) {
  return request.get<any, { code: number; data: KnowledgeGraphData }>('/api/knowledge/graph', {
    params: { courseId },
    ...(signal ? { signal, skipGlobalErrorMessage: true } : {}),
  })
}

export function createKnowledgeNode(
  data: {
    courseId: number
    catalogNodeId?: number
    nodeName: string
    nodeCode?: string
    description?: string
    difficulty: string
    level: number
    parentId?: number
  },
  expectedVersion?: number,
) {
  return request.post<any, { code: number; data: KnowledgeNodeRecord }>('/api/knowledge/nodes', data, {
    params: { expectedVersion },
  })
}

export function updateKnowledgeNode(
  nodeId: number,
  data: {
    courseId?: number
    catalogNodeId?: number
    nodeName?: string
    nodeCode?: string
    description?: string
    difficulty?: string
    level?: number
    parentId?: number
  },
  expectedVersion?: number,
) {
  return request.put<any, { code: number; data: KnowledgeNodeRecord }>(`/api/knowledge/nodes/${nodeId}`, data, {
    params: { expectedVersion },
  })
}

export function deleteKnowledgeNode(nodeId: number, expectedVersion?: number) {
  return request.delete<any, { code: number }>(`/api/knowledge/nodes/${nodeId}`, {
    params: { expectedVersion },
  })
}

export function createKnowledgeEdge(
  data: {
    sourceNodeId: number
    targetNodeId: number
    relationType: string
    weight?: number
  },
  expectedVersion?: number,
  syncHierarchy?: boolean,
) {
  return request.post<any, { code: number; data: KnowledgeEdgeRecord }>('/api/knowledge/edges', data, {
    params: { expectedVersion, ...(syncHierarchy == null ? {} : { syncHierarchy }) },
  })
}

export function updateKnowledgeEdge(
  edgeId: number,
  data: {
    sourceNodeId?: number
    targetNodeId?: number
    relationType?: string
    weight?: number
  },
  expectedVersion?: number,
  syncHierarchy?: boolean,
) {
  return request.put<any, { code: number; data: KnowledgeEdgeRecord }>(`/api/knowledge/edges/${edgeId}`, data, {
    params: { expectedVersion, ...(syncHierarchy == null ? {} : { syncHierarchy }) },
  })
}

export function deleteKnowledgeEdge(edgeId: number, expectedVersion?: number, syncHierarchy?: boolean) {
  return request.delete<any, { code: number }>(`/api/knowledge/edges/${edgeId}`, {
    params: { expectedVersion, ...(syncHierarchy == null ? {} : { syncHierarchy }) },
  })
}

export interface TeacherCourse {
  id: number
  courseName: string
  className: string
  semester: string
  classes: { id: number; className: string; status: string }[]
}

export function getTeacherCourses() {
  return request.get<any, { code: number; data: TeacherCourse[] }>('/api/knowledge/courses')
}

export interface LocalReview {
  units: number
  matchedUnits: number
  excluded: number
  matches: { code: string; kind: 'OPERATION' | 'MENTION'; occurrences: number; detail?: string | null }[]
  links: {
    sourceCode: string
    targetCode: string
    kind: 'FLOW' | 'SEQUENCE'
    reason: string
  }[]
}

export interface GraphPreview {
  conflicts?: Array<{ code: string; reason: string }>
  localReview?: LocalReview | null
  omittedSuggestions?: number
  id: string
  reused: string[]
  existingEdgeIndexes: number[]
  graphVersion: number
  expiresAt: string
  draft: AiKnowledgeGraphDraft
}

export interface GraphSelection {
  nodeCodes: string[]
  edgeIndexes: number[]
}

export function generateKnowledgeGraphDraft(courseId: number, file: File, guidance?: string | boolean) {
  const data = new FormData()
  data.append('courseId', String(courseId))
  data.append('file', file)
  if (typeof guidance === 'boolean') data.append('append', String(guidance))
  else if (guidance?.trim()) data.append('guidance', guidance.trim())
  return request.post<any, { code: number; data: GraphPreview }>('/api/ai/knowledge-graph-draft', data, {
    timeout: 210000,
    skipGlobalErrorMessage: true,
  })
}

// A separate endpoint keeps a legacy model-only backend from forwarding local uploads to a model.
export function extractLocalGraph(courseId: number, file: File) {
  const data = new FormData()
  data.append('courseId', String(courseId))
  data.append('file', file)
  return request.post<unknown, { code: number; data: GraphPreview }>(
    '/api/ai/knowledge-graph-draft/local',
    data,
    { timeout: 90000, skipGlobalErrorMessage: true },
  )
}

export function confirmKnowledgeGraph(id: string, courseId: number, selection?: GraphSelection | string[]) {
  const path = '/api/ai/knowledge-graph-draft/' + encodeURIComponent(id)
  const precise = selection && !Array.isArray(selection)
  const body = precise ? { nodeCodes: selection.nodeCodes, edgeIndexes: selection.edgeIndexes }
    : selection ? { nodeCodes: selection } : null
  return request.post(path + (precise ? '/confirm-selection' : '/confirm'), body, {
    params: { courseId },
    skipGlobalErrorMessage: true,
  })
}
