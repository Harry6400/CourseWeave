import { h } from 'vue'
import type { LocationQuery } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getKnowledgeGraph, getTeacherCourses, type KnowledgeNodeRecord } from '../../api/knowledge'
import { editions } from '../../api/editions'
import { getAllResources, type CourseResource } from '../../api/resources'
import { readScope, retiredEditionIds } from '../../resource/scope'
import { readKnowledgeIds } from '../../resource/materialPath'
import type { Draft } from '../lesson'

export async function roomFiles(courseId: number, classId: number) {
  const [resources, versions] = await Promise.all([
    getAllResources({ courseId }),
    editions(courseId),
  ])
  const byId = new Map(versions.data.map((v) => [v.id, v]))
  const replaced = retiredEditionIds(versions.data)
  const files = resources.filter((f) => {
    if (f.classId !== courseId && f.classId !== classId) return false
    if (replaced.has(f.id) || (!byId.has(f.id) && f.fileUrl?.startsWith('/api/resources/v1/editions/'))) return false
    const scope = readScope(byId.get(f.id), f.classId)
    return scope === '*' || scope.includes(classId)
  })
  return { files, versions: byId }
}

interface Selection {
  courseId: number
  classId: number
  version: number
  nodes: KnowledgeNodeRecord[]
  catalog: Awaited<ReturnType<typeof roomFiles>>
  draft: Draft
}

const invalid = () => Error('班级、图谱或附件已变化，请返回教学资源重新核对。原稿未改动。')

export function selectionIds(raw: unknown, limit: number) {
  if (typeof raw !== 'string' || !raw || raw.length > 17 * limit) return
  const parts = raw.split(',')
  if (
    parts.length > limit ||
    new Set(parts).size !== parts.length ||
    parts.some((p) => !/^[1-9]\d*$/.test(p) || !Number.isSafeInteger(Number(p)))
  )
    return
  return parts.map(Number)
}

/** Treat URLs as selections, never as proof of access. Resolve every item or reject the whole batch. */
export function materialSelection(query: LocationQuery, ctx: Selection) {
  const { classId, courseId, version, draft, nodes, catalog } = ctx
  if (
    query.classId !== String(classId) ||
    query.map !== String(courseId) ||
    query.v !== String(version) ||
    draft.graphVersion !== version ||
    query.review !== undefined ||
    query.panel !== undefined
  )
    throw invalid()
  const topics = selectionIds(query.topics, 100)
  const materials = selectionIds(query.materials, 50)
  if (!topics || !materials) throw invalid()
  const knowledgeNodeIds = [...new Set([...draft.knowledgeNodeIds, ...topics])]
  const resourceIds = [...new Set([...draft.resourceIds, ...materials])]
  if (knowledgeNodeIds.length > 100 || resourceIds.length > 50) throw invalid()
  const confirmed = new Map(
    nodes.filter((n) => n.courseId === courseId && n.status === 'CONFIRMED').map((n) => [n.id, n]),
  )
  const visible = new Map(catalog.files.map((f) => [f.id, f]))
  if (!knowledgeNodeIds.every((id) => confirmed.has(id)) || !resourceIds.every((id) => visible.has(id)))
    throw invalid()
  const selected = new Set(topics)
  const files = materials.map((id) => {
    const file = visible.get(id)!
    if (!readKnowledgeIds(file.knowledgeNodeIdsJson).some((id) => selected.has(id))) throw invalid()
    return file
  })
  const names = topics.map((id) => confirmed.get(id)!.nodeName)
  const stamps = files.map((f) => [
    f.id,
    f.updatedAt,
    f.resourceTitle,
    f.fileName,
    f.knowledgeNodeIdsJson,
    catalog.versions.get(f.id)?.citationVersion ?? catalog.versions.get(f.id)?.version,
  ])
  return {
    files,
    names,
    topics,
    patch: { knowledgeNodeIds, resourceIds },
    fingerprint: JSON.stringify([names, stamps]),
  }
}

function attachmentLabel(file: CourseResource) {
  return file.resourceTitle + ' · ' + file.fileName + ' #' + file.id
}

export async function confirmMaterials(
  query: LocationQuery,
  ctx: Selection,
  room: string,
  current: () => boolean,
) {
  const { classId, courseId, version } = ctx
  const initial = materialSelection(query, ctx)
  if (initial.topics.every(id => ctx.draft.knowledgeNodeIds.includes(id))
      && initial.files.every(file => ctx.draft.resourceIds.includes(file.id))) {
    if (current()) ElMessage.info('这些知识点和附件都已在本班草稿中，原稿未改动。')
    return
  }
  const message = h('div', { style: 'overflow-wrap:anywhere;max-height:45dvh;overflow:auto' }, [
    h('strong', room + ' · #' + classId),
    ...initial.names.map((name, i) =>
      h('p', (ctx.draft.knowledgeNodeIds.includes(initial.topics[i]) ? '已有知识点　' : '新增知识点　') + name)),
    h(
      'ul',
      initial.files.map((f) =>
        h('li', (ctx.draft.resourceIds.includes(f.id) ? '已有附件　' : '新增附件　') + attachmentLabel(f))),
    ),
    h('p', '保留原有选点与附件，重复项只加一次。确认后再核对本班权限，只修改草稿。'),
  ])
  if (
    !(await ElMessageBox.confirm(message, '从教学资源带入备课', {
      confirmButtonText: '追加知识点和附件',
      cancelButtonText: '保持原稿',
    }).then(
      () => true,
      () => false,
    )) ||
    !current()
  )
    return
  // Membership, graph and publication may have changed while the confirmation was open.
  const [courses, graph, catalog] = await Promise.all([
    getTeacherCourses(),
    getKnowledgeGraph(courseId),
    roomFiles(courseId, classId),
  ])
  if (!current()) return
  if (
    !courses.data
      .find((c) => c.id === courseId)
      ?.classes.some((c) => c.id === classId && c.status === 'OPEN') ||
    graph.data.courseId !== courseId ||
    graph.data.graphVersion !== version
  )
    throw invalid()
  const next = materialSelection(query, { ...ctx, nodes: graph.data.nodes, catalog })
  if (next.fingerprint !== initial.fingerprint) throw invalid()
  return { catalog, patch: next.patch }
}
