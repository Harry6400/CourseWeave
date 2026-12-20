import { edition, type EditionSummary } from '../api/editions'
import { getResourceDetail } from '../api/resources'
import type { State } from '../api/studio'
import { mentionsEdition } from '../flow/noteReference'

export interface ReplacementSource {
  id: number
  courseId: number
  edition?: EditionSummary
}

export async function replacementSource({ id, courseId, edition: expected }: ReplacementSource) {
  if (!expected || expected.id !== id || expected.version == null) return
  // Historical editions remain readable. Only a live resource can be the replacement target.
  const [{ data: live }, { data: item }] = await Promise.all([getResourceDetail(id), edition(courseId, id)])
  if (live.id !== id || live.classId !== courseId || item.id !== id || item.revision !== expected.revision ||
      item.version !== expected.version || item.audience !== expected.audience) return
  const topics = new Map<number, { name: string; count: number }>()
  for (const hit of item.confirmed) {
    const topic = topics.get(hit.nodeId) ?? { name: hit.name, count: 0 }
    topic.count++
    topics.set(hit.nodeId, topic)
  }
  return { revision: item.revision, count: item.confirmed.length, topics }
}

export function lessonUses({ content, revision }: State, id: number, editionRevision: number) {
  if (!Number.isSafeInteger(revision) || revision < 0 || !content || Array.isArray(content) ||
      typeof content !== 'object' || (content.designs !== undefined && !Array.isArray(content.designs))) {
    throw Error('无法核对备课记录')
  }
  const uses: string[] = []
  const citations: string[] = []
  const mentions: string[] = []
  function inspect(lesson: unknown, label: string) {
    if (!lesson || typeof lesson !== 'object' || !('resourceIds' in lesson) ||
        !Array.isArray(lesson.resourceIds) || !lesson.resourceIds.every(Number.isSafeInteger)) {
      throw Error('无法核对课次附件')
    }
    const title = 'title' in lesson && typeof lesson.title === 'string' ? lesson.title.trim() : ''
    const name = label + ' · ' + (title || '未命名设计')
    const refs = 'citations' in lesson ? lesson.citations : []
    if (!Array.isArray(refs) || refs.some(c => !Number.isSafeInteger(c?.resourceId) || c.resourceId <= 0 ||
      !Number.isSafeInteger(c?.revision) || c.revision <= 0)) throw Error('无法核对追问出处')
    if (lesson.resourceIds.includes(id)) uses.push(name)
    else if (refs.some(c => c.resourceId === id && c.revision === editionRevision)) citations.push(name)
    else if ('probes' in lesson && typeof lesson.probes === 'string' &&
      mentionsEdition(lesson.probes, id, editionRevision)) mentions.push(name)
  }
  if (content.draft !== undefined) inspect(content.draft, '当前稿')
  for (const lesson of content.designs ?? []) inspect(lesson, '存档')
  return { revision, uses, citations, mentions }
}
