import request from '../../api/request'

export function extractResourceKnowledge(resourceId: number, courseId?: number, version?: number) {
  return request.post<unknown, { code: number; data: { id: number; resultJson: string; status: string } }>(
    '/api/ai/knowledge-extract',
    { resourceId },
    { params: { courseId, version } },
  )
}
