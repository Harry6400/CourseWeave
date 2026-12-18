import request from '../../api/request'

export function extractResourceKnowledge(resourceId: number) {
  return request.post<any, { code: number; data: { id: number; resultJson: string; status: string } }>(
    '/api/ai/knowledge-extract',
    { resourceId },
  )
}
