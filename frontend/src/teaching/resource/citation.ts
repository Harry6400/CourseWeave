import type { LocationQuery } from 'vue-router'
import type { ClassCitation, Edition, EditionSummary, Hit } from '../api/editions'
import { materialTarget, type MaterialIndex } from './materialPath'
import { isDraft, readScope, retiredEditionIds } from './scope'

function positive(value: unknown) {
  if (typeof value !== 'string' || !/^[1-9]\d*$/.test(value)) return
  const id = Number(value)
  if (Number.isSafeInteger(id)) return id
}

function checkEdition(item: EditionSummary | undefined, id: number, revision: number, room: number) {
  if (!item || item.id !== id || item.revision !== revision || !Number.isSafeInteger(item.version) || item.version < 0)
    throw Error('资料已换版或移除，请重新核对当前版本。')
  const audience = readScope(item, room)
  if (audience !== '*' && !audience.includes(room)) throw Error('该版资料对指定教学班不可见。')
  const version = item.citationVersion ?? item.version
  if (!Number.isSafeInteger(version) || version < 0 || version > item.version)
    throw Error('引文版本无效，请刷新资料后重新核对。')
  return version
}

export function citationRequest(
  query: LocationQuery, index: MaterialIndex | undefined, rooms: number[], latest: Record<number, EditionSummary>,
) {
  const target = materialTarget(query, index, rooms)
  if (target.error) throw Error(target.error)
  const classId = positive(query.classId)
  const id = positive(query.resourceId)
  const revision = positive(query.edition)
  const fragment = positive(query.fragment)
  if (query.action !== 'locate' || !index || !target.node || !classId || !id || !revision ||
      (query.fragment !== undefined && !fragment)) throw Error('引文定位参数不完整或重复，请重新选择出处。')
  if (retiredEditionIds(Object.values(latest)).has(id))
    throw Error('资料已换版，请重新核对当前版本。')
  const version = checkEdition(latest[id], id, revision, classId)
  return { id, revision, version, classId, fragment, courseId: index.courseId,
    graphVersion: index.version, nodeId: target.node.id }
}

export type CitationRequest = ReturnType<typeof citationRequest>

export function confirmedSources(request: CitationRequest, item: ClassCitation, expectedQuote?: string) {
  const { id, revision, classId, version } = request
  if (item.id !== id || item.revision !== revision || item.version !== version ||
      item.courseId !== request.courseId || item.classId !== classId || item.graphVersion !== request.graphVersion)
    throw Error('确认引文或可见范围发生变化，请刷新资料后重试。')
  return matchingHits(request, item.confirmed, expectedQuote)
}

// A teacher can inspect an old excerpt without treating it as current evidence for the classroom.
export function historicalSources(
  request: CitationRequest, row: EditionSummary | undefined, detail: Edition, expectedQuote?: string,
) {
  if (!row?.restorable || isDraft(row) || isDraft(detail) || !expectedQuote || !request.fragment ||
      row.id !== request.id || detail.id !== row.id || row.revision !== request.revision ||
      row.revision !== detail.revision || row.version !== detail.version ||
      (row.citationVersion ?? row.version) !== request.version)
    throw Error('历史原文或确认记录已变化，请刷新资料后重新核对。')
  return matchingHits(request, detail.confirmed, expectedQuote)
}

function matchingHits({ fragment, nodeId }: CitationRequest, hits: Hit[], expectedQuote?: string) {
  const matches = hits.filter(hit =>
    hit.nodeId === nodeId && hit.quote?.trim() && (fragment == null || hit.number === fragment) &&
      (expectedQuote == null || hit.quote === expectedQuote),
  )
  if (!matches.length) throw Error('该知识点的引文已撤销或发生变化，请重新核对。')
  return matches
}
