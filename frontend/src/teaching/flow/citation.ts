import type { NodeUsageResult } from '../api/nodeUsage'
import type { Router } from 'vue-router'

type Scope = { courseId: number; classId: number; graphVersion: number }
type Source = NodeUsageResult['materials'][number]

// Older servers return the entire authorized course. Still filter by audience below.
// A scoped response must never be reused by the editor for course-wide deletion checks.
export function usageMatches(data: NodeUsageResult, scope: Omit<Scope, 'classId'> & { classId?: number }, nodeId: number) {
  return data.courseId === scope.courseId && data.graphVersion === scope.graphVersion && data.nodeId === nodeId
    && (data.classId === undefined || data.classId === (scope.classId ?? null))
}

export function hasMoreConfirmed(file: Source, partial: boolean) {
  return file.moreConfirmed ?? (partial && file.confirmed.length >= 4)
}

export function citationChoices(data: NodeUsageResult, report: Scope) {
  if (!usageMatches(data, report, data.nodeId)) return []
  return data.materials.filter((file) => file.visibleTo?.some((room) => room.id === report.classId))
    .flatMap((file) => {
      const hits = file.confirmed.filter((p) => p.quote?.trim())
      return hits.map((place, i) => ({
        file, place, route: citationRoute(report, data.nodeId, file, place),
        // The usage projection stops at four. The edition reader can check all confirmed hits.
        more: hasMoreConfirmed(file, data.partial) && i === hits.length - 1
          ? citationRoute(report, data.nodeId, file) : undefined,
      }))
    })
}

export function citationPosition(choices: ReturnType<typeof citationChoices>, router: Router, href: string) {
  return choices.findIndex(({ route, more }) =>
    router.resolve(route).href === href || (more && router.resolve(more).href === href))
}

/** Carry only identifiers. The resource page rechecks the current graph, edition and audience. */
export function citationRoute(scope: Scope, nodeId: number, file: Source, place?: Source['confirmed'][number]) {
  const { courseId, classId, graphVersion: v } = scope
  const fragment = place?.fragmentNumber
  return {
    path: '/teacher/resources',
    query: {
      action: 'locate', courseId, classId, v, nodeId, resourceId: file.id, edition: file.revision,
      ...(fragment != null && Number.isSafeInteger(fragment) && fragment > 0 ? { fragment } : {}),
    },
  }
}
