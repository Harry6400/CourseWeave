import type { TeachingClass } from './api/classes'
import type { KnowledgeNodeRecord } from './api/knowledge'
import { getAllResources, type CourseResource } from './api/resources'
import { getKnowledgeGraph } from './api/knowledge'
import { editions, type EditionSummary } from './api/editions'
import { lessonTitle } from './catalogLabels'
import { materialCoverage } from './materialCoverage'

type Chapter = { id: number; title: string; code?: string; parentId?: number; knowledgeNodeIds?: number[] }

export function catalogOf(course?: TeachingClass): Chapter[] {
  if (!course) return []
  try {
    const info = course.courseInfo ?? JSON.parse(course.courseInfoJson || '{}')
    if (!Array.isArray(info?.catalogNodes)) return []
    return info.catalogNodes.filter((c: Chapter) => c && Number.isSafeInteger(Number(c.id)) && Number(c.id) > 0)
      .map((c: Chapter) => ({
        id: Number(c.id), code: String(c.code || ''),
        title: lessonTitle(String(c.title || '未命名章节'), String(c.code || ''), !!Number(c.parentId)),
        parentId: Number(c.parentId) || undefined,
        knowledgeNodeIds: Array.isArray(c.knowledgeNodeIds) ? c.knowledgeNodeIds.map(Number) : [],
      }))
  } catch { return [] }
}

// Read versions and resources together. An unavailable scope must never be treated as a legacy file.
export async function loadPlanning(courseId: number, classes: TeachingClass[]) {
  const [result, resources, versions] = await Promise.all([
    getKnowledgeGraph(courseId), getAllResources({ courseId }), editions(courseId),
  ])
  if (result.data.courseId !== courseId || !Array.isArray(versions.data) || !Array.isArray(result.data.nodes))
    throw Error('无法核对课程资料')
  const ids = new Set(classes.filter(c => c.courseId === courseId).map(c => c.id))
  return { graphVersion: result.data.graphVersion, graph: result.data.nodes, files: resources.filter(f => ids.has(f.classId)), versions: versions.data }
}

export function compareMaterials(course: TeachingClass, classes: TeachingClass[], graph: KnowledgeNodeRecord[],
  files: CourseResource[], versions: EditionSummary[]) {
  const roster = classes.filter(c => c.courseId === course.id)
  const points = graph.filter(n => n && n.status === 'CONFIRMED' && n.courseId === course.id)
  const groups = materialCoverage(roster, points, files, versions)
  const catalog = catalogOf(course)
  const ordered = catalog.flatMap(c => c.parentId ? [] : [c, ...catalog.filter(s => s.parentId === c.id)])
  const known = new Set(ordered.map(c => c.id))
  // Keep older orphaned entries visible. A chapter row represents its own points only.
  return [...ordered, ...catalog.filter(c => !known.has(c.id))].map(chapter => {
    const ids = new Set(chapter.knowledgeNodeIds)
    const cells = groups.map(group => {
      const rows = group.rows.filter(r => ids.has(r.point.id) || r.point.catalogNodeId === chapter.id)
      return { id: group.id, className: group.className, archived: group.status != null && group.status !== 'OPEN',
        unknown: group.unknown, rows,
        missing: rows.filter(r => !r.files.length).map(r => r.point) }
    })
    // Imported headings can already include their code. Keep the original for standalone titles.
    const { code, title } = chapter
    const titleBesideCode = code && title.startsWith(code) && /^\s+\S/.test(title.slice(code.length))
      ? title.slice(code.length).trimStart() : title
    return { ...chapter, titleBesideCode, cells }
  })
}

// The studio re-reads this graph and asks for confirmation before changing the editor.
export function lessonDesign(courseId: number, classId: number, version: number, ids: number[]) {
  if (!Number.isSafeInteger(version) || version < 0 || !ids.length || ids.length > 100 ||
    ![courseId, classId, ...ids].every(id => Number.isSafeInteger(id) && id > 0) || new Set(ids).size !== ids.length) return
  return { path: '/teacher/studio', query: { map: courseId, classId, v: version, topics: ids.join(',') } }
}

export type Lesson = { date: string; time: string; classId: number; chapterId: number; room: string }
export function dateKey(date: Date) {
  return [date.getFullYear(), String(date.getMonth()+1).padStart(2,'0'), String(date.getDate()).padStart(2,'0')].join('-')
}
export function weekOf(key: string) {
  const day = new Date(key + 'T12:00:00')
  day.setDate(day.getDate() - (day.getDay() + 6) % 7)
  return Array.from({ length: 7 }, (_, i) => {
    const d = new Date(day)
    d.setDate(d.getDate() + i)
    return dateKey(d)
  })
}
export function isLesson(item: unknown): item is Lesson {
  const l = item as Partial<Lesson> | null
  return !!l && typeof l.date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(l.date)
    && dateKey(new Date(l.date + 'T12:00:00')) === l.date && typeof l.classId === 'number' && l.classId > 0
    && typeof l.chapterId === 'number' && l.chapterId > 0
    && typeof l.time === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(l.time) && typeof l.room === 'string'
    && Number.isSafeInteger(l.classId) && Number.isSafeInteger(l.chapterId)
}
export function readLessons(key: string): Lesson[] {
  try {
    const entries = JSON.parse(localStorage.getItem(key) || '[]')
    return Array.isArray(entries) ? entries.filter(isLesson) : []
  } catch { return [] }
}
