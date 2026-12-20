import request from '../../api/request'

interface Material {
  id: number
  title: string
  revision: number
  moreConfirmed?: boolean
  visibleTo: { id: number; name: string }[]
  confirmed: { location: string; second?: number | null; quote: string; fragmentNumber?: number | null }[]
}

interface ClassUse {
  classId: number
  className: string
  graphVersion: number
}

export interface NodeUsageResult {
  courseId: number
  classId?: number | null
  nodeId: number
  graphVersion: number
  materials: Material[]
  designs: (ClassUse & { title: string; archived: boolean; classOpen: boolean })[]
  references: (ClassUse & { id: number })[]
  partial: boolean
}

export const getNodeUsage = (courseId: number, nodeId: number, graphVersion: number, signal?: AbortSignal, classId?: number) =>
  request.get<unknown, { data: NodeUsageResult }>(`/api/knowledge/v1/nodes/${nodeId}/usage`, {
    params: { courseId, graphVersion, ...(classId == null ? {} : { classId }) }, signal, skipGlobalErrorMessage: true,
  })
