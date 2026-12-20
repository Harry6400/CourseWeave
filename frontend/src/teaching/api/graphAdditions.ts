import type { KnowledgeGraphData } from './knowledge'
import request from '../../api/request'

export interface TemplateItem {
  code: string
  name: string
  description: string
  difficulty: string
  parentCode: string | null
  status: 'MISSING' | 'EXISTING' | 'CONFLICT'
  reason: string
  existingId: number | null
}
interface Link {
  sourceCode: string
  targetCode: string
  relationType: string
  reason?: string
}
export interface Selection {
  courseId: number
  expectedVersion: number
  codes: string[]
}
export interface AdditionPreview {
  courseId: number
  graphVersion: number
  fingerprint: string
  items: TemplateItem[]
  addedCodes: string[]
  requiredCodes: string[]
  links: Link[]
  blocked: Link[]
}
export interface Receipt {
  courseId: number
  graphVersion: number
  addedNodes: number
  addedEdges: number
  nodeIds: Record<string, number>
}
const base = '/api/knowledge/v1/python-template/'
export const referenceCourse = (courseId: number, signal: AbortSignal) =>
  request.get<unknown, { data: KnowledgeGraphData }>(base.slice(0, -1), {
    params: { courseId, scope: 'course' },
    signal,
    skipGlobalErrorMessage: true,
  })

export const previewAdditions = (data: Selection, signal: AbortSignal) =>
  request.post<unknown, { data: AdditionPreview }>(base + 'preview-additions', data, {
    signal,
    skipGlobalErrorMessage: true,
  })
export const confirmAdditions = (data: Selection, fingerprint: string) =>
  request.post<unknown, { data: Receipt }>(
    base + 'confirm-additions',
    { ...data, fingerprint },
    {
      skipGlobalErrorMessage: true,
    },
  )
