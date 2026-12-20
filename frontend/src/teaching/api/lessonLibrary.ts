import request from '../../api/request'
import type { Draft, Notebook } from '../studio/lesson'

export interface LessonSummary {
  id: number
  title: string
  type: string
  graphVersion: number
  topics: string[]
  fileCount: number
  savedAt: string
  edition: number
}

export interface LessonShelf {
  items: LessonSummary[]
  limit: number
  usedChars: number
  maxChars: number
}

type Plan = Draft['plan']
type ReusablePlan = {
  coverage: Plan['coverage']
  oral: Pick<Plan['oral'], 'topic' | 'questions'>
  transfer: Pick<Plan['transfer'], 'algorithm' | 'scenes' | 'columns' | 'hints'>
}

export interface LessonPreview {
  summary: LessonSummary
  draft: Omit<Draft, 'plan'> & { plan?: ReusablePlan | null }
  graphVersion: number
  revision: number
  topics: { id: number; name: string; currentName?: string | null }[]
  files: { id: number; title: string; revision: number; available: boolean; changed: boolean }[]
}

export type CaptureMode = 'KEEP' | 'NEXT'
export interface Receipt {
  summary: LessonSummary
  revision: number
  reused: boolean
}

type Result<T> = { data: T }
export interface LessonSourceHistory {
  items: { title: string; edition: number; kind: 'ATTACHMENT' | 'CITATION' | 'MARKER' }[]
  partial: boolean
}

export function lessonSourceHistory(courseId: number, classId: number, id: number, version: number, signal: AbortSignal) {
  const url = '/api/classes/' + courseId + '/studio/v1/' + classId + '/library/materials/' + id
  return request.get<unknown, Result<LessonSourceHistory>>(url, {
    params: { version }, signal, skipGlobalErrorMessage: true,
  })
}

export function lessonLibrary(courseId: number, classId: number) {
  const url = '/api/classes/' + courseId + '/studio/v1/' + classId + '/library'
  return {
    list: (signal: AbortSignal) =>
      request.get<unknown, Result<LessonShelf>>(url, { signal, skipGlobalErrorMessage: true }),
    preview: (id: number, signal: AbortSignal) =>
      request.get<unknown, Result<LessonPreview>>(url + '/' + id, { signal, skipGlobalErrorMessage: true }),
    capture: (revision: number, mode: CaptureMode, content: Notebook) =>
      request.post<unknown, Result<Receipt>>(url, { revision, mode, content }, { skipGlobalErrorMessage: true }),
  }
}

export function lessonLibraryError(error: unknown) {
  const detail = (error as { response?: { data?: { message?: unknown } } })?.response?.data?.message
  if (typeof detail === 'string' && detail) return detail
  return error instanceof Error && error.message ? error.message : '本班教案暂时无法读取，请重试'
}
