import request from '../../api/request'

export interface RemovalSummary {
  id: number
  kind: 'NODE' | 'EDGE'
  label: string
  removedVersion: number
  removedAt: string
  edgeCount: number
}

export interface RemovalPage {
  graphVersion: number
  items: RemovalSummary[]
  more: boolean
}

export interface RemovalPreview {
  summary: RemovalSummary
  graphVersion: number
  node?: {
    id: number
    name: string
    code?: string | null
    description?: string | null
    parent?: string | null
  } | null
  edges: {
    id: number
    source: string
    target: string
    relationType: string
    problem?: string | null
  }[]
  problems: string[]
  restorable: boolean
}

export interface RestoreResult {
  graphVersion: number
  nodeId?: number | null
  edges: number
}

const path = '/api/knowledge/v1/removals'

export function getRemovals(courseId: number, before?: number, signal?: AbortSignal) {
  return request.get<unknown, { data: RemovalPage }>(path, {
    params: before == null ? { courseId } : { courseId, before },
    signal,
    skipGlobalErrorMessage: true,
  })
}

export function getRemoval(courseId: number, id: number, graphVersion: number, signal?: AbortSignal) {
  return request.get<unknown, { data: RemovalPreview }>(path + '/' + id, {
    params: { courseId, graphVersion },
    signal,
    skipGlobalErrorMessage: true,
  })
}

export function restoreRemoval(courseId: number, id: number, graphVersion: number) {
  return request.post<unknown, { data: RestoreResult }>(path + '/' + id + '/restore', null, {
    params: { courseId, graphVersion },
    skipGlobalErrorMessage: true,
  })
}
