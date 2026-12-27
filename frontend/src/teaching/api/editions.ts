import request from '../../api/request'
import type { createResource, updateResource } from './resources'

const path = '/api/resources/v1/editions'
export interface EditionSummary {
  seriesId?: number; seriesVersion?: string; active?: boolean; restorable?: boolean
  futureClasses?: boolean; citationVersion?: number; fileName?: string
  id: number; previousId?: number; revision: number; version: number; audience: string; draft?: boolean
}
interface Fragment { number: number; location: string; second?: number | null; text: string }
export interface Hit extends Fragment {
  nodeId: number; name: string; quote: string; term: string; context: string
}
export interface Edition extends EditionSummary {
  purpose?: string; fileUrl: string; fileName: string; hits: Hit[]; confirmed: Hit[]
  changes: { old: Hit; state: string; candidates: Fragment[] }[]
}

export function editions(courseId: number) {
  return request.get<unknown, { data: EditionSummary[] }>(path, { params: { courseId } })
}
export function edition(courseId: number, id: number) {
  return request.get<unknown, { data: Edition }>(path + '/' + id, { params: { courseId } })
}
interface CitationScope {
  id: number; courseId: number; classId: number; graphVersion: number; revision: number; version: number
}
export type ClassCitation = CitationScope & Pick<Edition, 'fileName' | 'fileUrl' | 'confirmed'>

// Teacher history also contains retired editions. Only the classroom reader checks current visibility.
export function classCitation(scope: CitationScope & { nodeId: number }, signal: AbortSignal) {
  const { id, courseId, classId, graphVersion, nodeId, revision, version } = scope
  return request.get<unknown, { data: ClassCitation }>(path + '/' + id + '/citation', {
    params: { courseId, classId, graphVersion, nodeId, revision, version }, signal, skipGlobalErrorMessage: true,
  })
}
export function saveHits(courseId: number, item: Edition, positions: number[], purpose: string) {
  return request.post<unknown, { data: Edition }>(path + '/' + item.id + '/confirm',
    { version: item.version, positions, purpose }, { params: { courseId }, skipGlobalErrorMessage: true })
}
export function editEdition(courseId: number, id: number, version: number, audience: number[] | undefined,
  metadata: Parameters<typeof updateResource>[1], draft?: boolean, seriesVersion?: string, keepScope?: boolean) {
  return request.put(path + '/' + id, { version, audience, metadata, draft, seriesVersion, keepScope },
    { params: { courseId }, skipGlobalErrorMessage: true })
}
export function adoptEdition(courseId: number, id: number, seriesVersion: string, classIds: number[]) {
  if (!seriesVersion || !classIds.length) throw new Error('请重新核对版本和采用班级')
  return request.post<unknown, { data: EditionSummary[] }>(path + '/' + id + '/adopt', { seriesVersion, classIds },
    { params: { courseId }, skipGlobalErrorMessage: true })
}
export function uploadEdition(input: Parameters<typeof createResource>[0] & {
  previousId?: number; previousVersion?: number; seriesVersion?: string; keepScope?: boolean; audience?: number[]; draft?: boolean
  subtitle?: File; transcribe?: boolean; analyze?: boolean
}) {
  // Empty arrays disappear from multipart requests. The server treats an absent audience as all classes.
  if (!input.draft && input.audience?.length === 0) throw new Error('请选择发布班级')
  const form = new FormData()
  for (const [name, value] of Object.entries(input)) {
    if (value == null || name === 'uploaderId' || (name === 'audience' && input.draft)) continue
    if (Array.isArray(value)) value.forEach(id => form.append(name, String(id)))
    else form.append(name === 'classId' ? 'courseId' : name, value instanceof File ? value : String(value))
  }
  return request.post<unknown, { data: Edition }>(path, form, { timeout: 185000, skipGlobalErrorMessage: true })
}
