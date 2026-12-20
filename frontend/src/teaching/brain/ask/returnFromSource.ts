import { createCitationReturn } from '../../flow/citationReturn'
import type { GraphInsight } from '../../api/graphInsight'
import type { Question } from '../../graph/coaching/coach'

export type PendingQuestion = { draft: string; context?: number }
type Conversation = PendingQuestion & { turns: Question[]; cursor: number }
const useVisit = createCitationReturn<{ revision: number; conversation: Conversation }>()

export function useSourceReturn(report: () => GraphInsight, capture: () => Conversation) {
  const matches = (target: Pick<GraphInsight, 'courseId' | 'classId' | 'graphVersion'>) => {
    const current = report()
    return current.courseId === target.courseId && current.classId === target.classId &&
      current.graphVersion === target.graphVersion
  }
  const visit = useVisit((target) => {
    if (matches(target)) return { revision: report().revision, conversation: capture() }
  })
  if (visit && matches(visit.target) && visit.data.revision === report().revision)
    return { href: visit.href, conversation: visit.data.conversation }
}
