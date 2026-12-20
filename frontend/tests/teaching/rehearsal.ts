import { dimensions, fresh, type Notebook } from '../../src/teaching/studio/lesson'
import { differentiate } from '../../src/teaching/studio/feedback/differentiation'
import type { KnowledgeGraphData } from '../../src/teaching/api/knowledge'
import type { GraphInsight, InsightNode } from '../../src/teaching/api/graphInsight'
import type { EvidenceReport, FollowUpCounts } from '../../src/teaching/api/studio'

type People = ReturnType<typeof differentiate>['students']
const assisted = new Set(['AI 解释报错', 'AI 给出思路', 'AI 提供代码'])
function counts(rows: People): FollowUpCounts {
  const tally = (key: string) => rows.filter((person) => person.status === key).length
  return {
    people: rows.length,
    passed: tally('独立通过'),
    needsPractice: tally('独立需练习'),
    pending: tally('待复测'),
    absent: tally('缺席'),
    blank: tally('未作答'),
    notScheduled: tally('未安排'),
    unverified: tally('证据不全待核实') + tally('已作答待核实'),
  }
}

/** Synthetic demonstration only. There are no writes to disk, Web Storage or the network. */
export function rehearsal(graph: KnowledgeGraphData, initial: Notebook) {
  const rooms = new Map([
    [91, { revision: 1, content: structuredClone(initial) }],
    [92, { revision: 0, content: fresh() }],
  ])
  const nodes = graph.nodes.filter((n) => n.status === 'CONFIRMED')
  const byId = new Map(nodes.map((n) => [n.id, n]))
  const { courseId, graphVersion } = graph
  function read(classId: number) {
    const state = rooms.get(classId)
    return state ? { ...structuredClone(state), mode: 'OFF', preference: '' } : undefined
  }
  function save(classId: number, request: { revision: number; content: Notebook }) {
    const state = rooms.get(classId)
    if (!state || request.revision !== state.revision)
      return { code: 409, message: '演示班级或版本已变化，请重新进入该班。' }
    const book = request.content
    if (
      !book?.draft ||
      !Array.isArray(book.designs) ||
      !Array.isArray(book.observations) ||
      !Array.isArray(book.practice?.retests)
    )
      return { code: 400, message: '请核对备课记录' }
    if (
      [book.draft, ...book.designs].some(
        (d) =>
          !Array.isArray(d.knowledgeNodeIds) ||
          d.knowledgeNodeIds.some((id) => !byId.has(id)) ||
          (d.knowledgeNodeIds.length > 0 && d.graphVersion !== graphVersion),
      )
    )
      return { code: 409, message: '请核对演示图谱版本和知识点' }
    rooms.set(classId, { content: structuredClone(book), revision: state.revision + 1 })
    return { code: 200, data: read(classId) }
  }
  function evidence(
    classId: number,
    request: { revision: number; task: string; knowledgeNodeId: number },
  ): EvidenceReport | undefined {
    const state = rooms.get(classId),
      node = byId.get(request.knowledgeNodeId)
    if (!state || !node || state.revision !== request.revision) return
    const book = state.content
    const { task, knowledgeNodeId } = request
    const design = [book.draft, ...book.designs].find((d) => d.title === task)
    if (!design || design.graphVersion !== graphVersion || !design.knowledgeNodeIds.includes(knowledgeNodeId))
      return
    const { students, conflict } = differentiate(book, nodes, task, node.nodeName)
    if (conflict || !students.length) return
    return {
      schema: 'courseweave.teaching.evidence.v1',
      courseId,
      classId,
      revision: state.revision,
      task,
      graphVersion,
      knowledgeNodeId,
      topic: node.nodeName,
      observations: students.length,
      all: counts(students),
      withAiHelp: counts(students.filter((s) => assisted.has(s.row.help))),
      dimensions: dimensions.map((name, i) => ({
        name,
        shown: students.filter((s) => s.levels[i] === '已展示').length,
        practice: students.filter((s) => s.levels[i] === '需练习').length,
        unknown: students.filter((s) => s.levels[i] === '待核实').length,
      })),
    }
  }
  function insights(classId: number): GraphInsight | undefined {
    const state = rooms.get(classId)
    if (!state) return
    const rows = new Map<number, InsightNode>()
    function point(nodeId: number) {
      if (!rows.has(nodeId))
        rows.set(nodeId, {
          nodeId,
          quotes: 0,
          designs: 0,
          observed: 0,
          passed: 0,
          needsPractice: 0,
          pending: 0,
        })
      return rows.get(nodeId)!
    }
    if (byId.has(7)) point(7).quotes = 1
    const book = state.content
    for (const design of [book.draft, ...book.designs]) {
      if (design.graphVersion !== graphVersion) continue
      for (const id of new Set(design.knowledgeNodeIds)) if (byId.has(id)) point(id).designs++
    }
    const seen = new Set<string>()
    let partialNotebook = false
    for (const o of book.observations) {
      const key = JSON.stringify([o.topic, o.task])
      if (seen.has(key)) continue
      seen.add(key)
      const id = nodes.find((n) => n.nodeName === o.topic)?.id
      if (id == null) {
        partialNotebook = true
        continue
      }
      const result = evidence(classId, { revision: state.revision, task: o.task, knowledgeNodeId: id })
      if (!result) {
        partialNotebook = true
        continue
      }
      const slot = point(id)
      slot.observed += result.all.people
      slot.passed += result.all.passed
      slot.needsPractice += result.all.needsPractice
      slot.pending += result.all.pending
    }
    return {
      courseId,
      classId,
      graphVersion,
      revision: state.revision,
      partialNotebook,
      partialMaterials: false,
      nodes: [...rows.values()],
    }
  }
  function designs(nodeId: number) {
    return [...rooms].flatMap(([classId, { content }]) =>
      [content.draft, ...content.designs].flatMap((d) =>
        d.knowledgeNodeIds.includes(nodeId)
          ? [{ classId, title: d.title, graphVersion: d.graphVersion }]
          : [],
      ),
    )
  }
  return { read, save, insights, evidence, designs }
}
