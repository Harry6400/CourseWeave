import type { CourseResource } from './api/resources'
import type { EditionSummary } from './api/editions'
import { readScope } from './flow/materialScope'

export function linkedIds(json?: string | null): number[] | null {
  if (!json) return []
  try {
    const raw = JSON.parse(json)
    if (!Array.isArray(raw)) return null
    if (!raw.every(item => typeof item === 'number' || (typeof item === 'string' && /^[1-9]\d*$/.test(item)))) return null
    const ids = raw.map(Number)
    return ids.every(id => Number.isSafeInteger(id) && id > 0) ? [...new Set(ids)] : null
  } catch { return null }
}

// Count explicit associations only. A page hit, attendance and mastery are different facts.
export function materialCoverage<P extends { id: number; nodeName: string }>(
  classes: { id: number; className: string; status?: string }[],
  points: P[],
  resources: Pick<CourseResource, 'id' | 'classId' | 'resourceTitle' | 'knowledgeNodeIdsJson'>[],
  editions: EditionSummary[] = [],
) {
  const byId = new Map(editions.map(item => [item.id, item]))
  const parsed = resources.map(file => ({
    file, ids: linkedIds(file.knowledgeNodeIdsJson), scope: readScope(byId.get(file.id), file.classId),
  }))
  return classes.map(cls => {
    const own = parsed.filter(({ file, scope }) =>
      (!byId.has(file.id) || !cls.status || cls.status === 'OPEN') && (scope === '*' || scope.includes(cls.id)))
    const rows = points.map(point => ({
      point,
      files: own.filter(item => item.ids?.includes(point.id)).map(item => item.file),
    }))
    return { ...cls, rows, unknown: own.filter(item => item.ids === null).length,
      missing: rows.filter(item => !item.files.length).map(item => item.point) }
  })
}

export function reusableFiles(resources: CourseResource[], classId: number, pointId: number, editions: EditionSummary[] = []) {
  const versioned = new Set(editions.map(item => item.id))
  const present = new Set(resources.filter(r => r.classId === classId).map(r => r.fileUrl))
  return resources.filter(file => !versioned.has(file.id) && file.classId !== classId && file.resourceType !== 'LINK'
    && file.fileUrl?.startsWith('/uploads/') && file.updatedAt && !present.has(file.fileUrl)
    && linkedIds(file.knowledgeNodeIdsJson)?.includes(pointId))
}
