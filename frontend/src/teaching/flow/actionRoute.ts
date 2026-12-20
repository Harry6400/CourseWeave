import type { GraphInsight } from '../api/graphInsight'

export type FocusAction = 'design' | 'observations' | 'retests' | 'evidence' | 'append' | 'graph' | 'resources'

export function actionRoute(snapshot: GraphInsight, nodeId: number, action: FocusAction) {
  const { courseId, classId, graphVersion: v } = snapshot
  const path = '/teacher/studio'
  if (action === 'resources') return { path: '/teacher/resources', query: { courseId, classId, nodeId, v } }
  if (action === 'graph')
    return { path: '/teacher/knowledge-graph', query: { courseId, classId, insights: '1', nodeId, v } }
  if (action === 'append') return { path, query: { classId, v, map: courseId, topics: String(nodeId) } }
  if (action === 'evidence') return { path, query: { classId, v, nodeId, panel: 'evidence' } }
  if (action === 'design' || action === 'retests' || action === 'observations')
    return { path, query: { courseId, classId, v, nodeId, panel: action } }
  throw new Error('无法识别教学操作')
}
