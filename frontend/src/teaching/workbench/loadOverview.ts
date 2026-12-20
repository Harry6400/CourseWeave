import { getOverview, type TeachingOverview } from '../api/overview'
import { getClasses, type PageResult } from '../api/classes'
import { getResources } from '../api/resources'
import { getTeacherStudents } from '../api/teacherStudents'
import { getKnowledgeGraph } from '../api/knowledge'
import { pythonClasses } from '../course'

/** Only older deployments without the overview endpoint need the individual requests. */
export async function loadOverview(): Promise<TeachingOverview> {
  let data: TeachingOverview
  try {
    data = (await getOverview()).data
  } catch (e) {
    if ((e as { response?: { status?: number } })?.response?.status !== 404) throw e
    data = await legacy()
  }
  // Missing class data is a failed read. Only an explicit empty roster means no course.
  if (!Array.isArray(data.rooms)) throw Error('无法核对教学班')
  const nodes = data.graph?.nodes
  const usable =
    Array.isArray(nodes) &&
    (data.graph?.courseId == null || data.graph.courseId === data.rooms[0]?.id) &&
    nodes.every((node) => !!node?.status && Number.isSafeInteger(node.id) && typeof node.nodeName === 'string')
  const confirmed = usable ? nodes.filter((n) => n.status === 'CONFIRMED').length : undefined
  const linked = Array.isArray(data.linked) ? data.linked.filter((id) => Number.isSafeInteger(id) && id > 0) : []
  return {
    ...data,
    confirmedCount: data.confirmedCount ?? confirmed,
    graph: usable ? data.graph : undefined,
    recent: Array.isArray(data.recent) && (data.recent.length || data.resourceCount === 0) ? data.recent : undefined,
    partial: data.partial !== false || linked.length !== data.linked?.length,
    linked,
  }
}

// Some older servers paginate, others return every record in the first response.
// Bound the fallback and never turn an incomplete page into a course total.
async function readPages<T extends { id: number }>(
  request: (params: { page: number; pageSize: number }) => Promise<{ data: PageResult<T> }>,
) {
  const records = new Map<number, T>()
  const pageSize = 1000
  for (let page = 1; page <= 5; page++) {
    const { data } = await request({ page, pageSize })
    const before = records.size
    for (const row of data.records) records.set(row.id, row)
    if (data.total == null ? data.records.length < (data.pageSize || pageSize) : records.size === data.total)
      return [...records.values()]
    if (records.size === before) break
  }
  throw Error('列表不完整')
}

async function legacy(): Promise<TeachingOverview> {
  const classes = await readPages(getClasses)
  const rooms = pythonClasses(classes)
  const other = classes.length > rooms.length ? { hasOtherCourses: true, legacyRooms: classes } : {}
  if (!rooms.length) return { rooms, linked: [], partial: false, ...other }
  // Older student totals can include other courses. Never sum per-room counts across shared enrolments.
  const [people, files, knowledge] = await Promise.allSettled([
    rooms.length === classes.length
      ? getTeacherStudents({ pageSize: 1 })
      : rooms.length === 1
        ? getTeacherStudents({ pageSize: 1, classId: rooms[0].id })
        : undefined,
    readPages(getResources),
    getKnowledgeGraph(rooms[0].id),
  ])
  const graph = knowledge.status === 'fulfilled' ? knowledge.value.data : undefined
  const ids = new Set(rooms.map((c) => c.id))
  const resources =
    files.status === 'fulfilled'
      ? files.value
          .filter((file) => ids.has(file.classId))
          .sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || '') || b.id - a.id)
      : undefined
  const linked = new Set<number>()
  let partial = !resources || resources.length > 5000
  for (const file of resources?.slice(0, 5000) ?? []) {
    const raw = file.knowledgeNodeIdsJson
    if (raw == null) continue
    if (typeof raw !== 'string' || raw.length > 8192) {
      partial = true
      continue
    }
    if (!raw.trim()) continue
    try {
      const tags: unknown = JSON.parse(raw)
      if (!Array.isArray(tags)) {
        partial = true
        continue
      }
      for (const tag of tags) {
        const id = typeof tag === 'string' && /^[1-9][0-9]*$/.test(tag) ? Number(tag) : tag
        if (Number.isSafeInteger(id) && id > 0) linked.add(id)
        else partial = true
      }
    } catch {
      partial = true
    }
  }
  return {
    rooms,
    ...other,
    graph,
    studentCount: people.status === 'fulfilled' ? people.value?.data.total : undefined,
    resourceCount: resources?.length,
    recent: resources?.slice(0, 5),
    linked: [...linked],
    partial,
  }
}
