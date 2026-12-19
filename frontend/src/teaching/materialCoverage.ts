import type { CourseResource } from './api/resources'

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
export function materialCoverage(
  classes: { id: number; className: string }[],
  points: { id: number; nodeName: string }[],
  resources: Pick<CourseResource, 'id' | 'classId' | 'resourceTitle' | 'knowledgeNodeIdsJson'>[],
) {
  const parsed = resources.map(file => ({ file, ids: linkedIds(file.knowledgeNodeIdsJson) }))
  return classes.map(cls => {
    const own = parsed.filter(item => item.file.classId === cls.id)
    const rows = points.map(point => ({
      point,
      files: own.filter(item => item.ids?.includes(point.id)).map(item => item.file),
    }))
    return { ...cls, rows, unknown: own.filter(item => item.ids === null).length,
      missing: rows.filter(item => !item.files.length).map(item => item.point) }
  })
}

export function reusableFiles(resources: CourseResource[], classId: number, pointId: number) {
  const present = new Set(resources.filter(r => r.classId === classId).map(r => r.fileUrl))
  return resources.filter(file => file.classId !== classId && file.resourceType !== 'LINK'
    && file.fileUrl?.startsWith('/uploads/') && file.updatedAt && !present.has(file.fileUrl)
    && linkedIds(file.knowledgeNodeIdsJson)?.includes(pointId))
}
