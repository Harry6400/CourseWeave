import request from '../../api/request'
import type { GraphPreview } from './knowledge'

export interface GraphJob {
  id: string
  phase: 'READY' | 'RUNNING' | 'COMPLETE' | 'FAILED' | 'CANCELLED'
  graphVersion: number
  completed: number
  total: number
  characters: number
  expiresAt: string
  message?: string | null
  preview?: GraphPreview | null
}

type Response<T = GraphJob> = { data: T }
const base = '/api/ai/knowledge-graph-draft/jobs'

export function graphJobs(courseId: number) {
  const options = { params: { courseId }, skipGlobalErrorMessage: true }
  const path = (id: string) => base + '/' + encodeURIComponent(id)
  return {
    current: (signal: AbortSignal) =>
      request.get<unknown, Response<GraphJob | null>>(base, { ...options, signal }),
    prepare(file: File, guidance?: string) {
      const data = new FormData()
      data.append('file', file)
      if (guidance?.trim()) data.append('guidance', guidance.trim())
      return request.post<unknown, Response>(base, data, { ...options, timeout: 90000 })
    },
    start: (id: string, approvedBatches: number) =>
      request.post<unknown, Response>(path(id) + '/start', null, {
        ...options,
        params: { courseId, approvedBatches },
      }),
    get: (id: string, signal: AbortSignal) => request.get<unknown, Response>(path(id), { ...options, signal }),
    cancel: (id: string) => request.delete<unknown, Response>(path(id), options),
  }
}
