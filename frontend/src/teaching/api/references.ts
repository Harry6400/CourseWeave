import request from '../../api/request'
import type { KnowledgeNodeRecord } from './knowledge'

export interface ReferenceRequest {
  courseId: number
  classId: number
  graphVersion: number
  knowledgeNodeIds: number[]
}

export interface Selection {
  courseId: number
  classId: number
  className: string
  graphVersion: number
  nodes: Pick<KnowledgeNodeRecord, 'id' | 'nodeName' | 'nodeCode' | 'catalogNodeId' |
    'description' | 'sourceType' | 'sourceLocation' | 'sourceQuote'>[]
}

export interface Receipt {
  id: number
  createdAt: string
  selection: Selection
}

export type Summary = Omit<Selection, 'nodes' | 'courseId'> & Omit<Receipt, 'selection'> & { nodeCount: number }

const path = '/api/knowledge/v1/references'
type Result<T> = { data: T; code: number }
const quiet = { skipGlobalErrorMessage: true }

export const validateReference = (body: ReferenceRequest) =>
  request.post<unknown, Result<Selection>>(path + '/validate', body, quiet)

export const confirmReference = (body: ReferenceRequest) =>
  request.post<unknown, Result<Receipt>>(path, body, quiet)

export const listReferences = (courseId: number, before?: number) =>
  request.get<unknown, Result<Summary[]>>(path, { params: { courseId, before }, ...quiet })

export const getReference = (courseId: number, id: number) =>
  request.get<unknown, Result<Receipt>>(path + '/' + id, { params: { courseId }, ...quiet })
