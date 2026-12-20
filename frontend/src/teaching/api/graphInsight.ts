import request from '../../api/request'

/** Latest valid observation for each (task, topic, alias). These counts are not class headcounts. */
export interface InsightNode {
  nodeId: number
  quotes: number
  designs: number
  observed: number
  passed: number
  needsPractice: number
  pending: number
}

export interface GraphInsight {
  courseId: number
  classId: number
  graphVersion: number
  revision: number
  partialMaterials: boolean
  partialNotebook: boolean
  /** Sparse rows. A missing count is only known to be zero when the corresponding source is complete. */
  nodes: InsightNode[]
}

export const getGraphInsight = (
  courseId: number,
  classId: number,
  graphVersion: number,
  signal?: AbortSignal,
) =>
  request.get<unknown, { data: GraphInsight }>('/api/knowledge/v1/insights', {
    params: { courseId, classId, graphVersion },
    signal,
    skipGlobalErrorMessage: true,
  })
