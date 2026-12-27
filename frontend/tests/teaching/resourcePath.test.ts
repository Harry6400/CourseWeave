import { it, expect } from 'vitest'
import {
  type TaggedMaterial,
  lessonPack,
  materialIndex,
  materialCoverage,
  materialPlan,
  materialTarget,
  projectCoverage,
  readKnowledgeIds,
  reviewedIds,
} from '../../src/teaching/resource/materialPath'
import type { Edition } from '../../src/teaching/api/editions'
import type { KnowledgeGraphData } from '../../src/teaching/api/knowledge'
import { management } from './managementFixtures'
import sample from './courseSample.json'
import { citationRequest } from '../../src/teaching/resource/citation'
import { readScope, retiredEditionIds } from '../../src/teaching/resource/scope'
import { buildTitleHints } from '../../src/teaching/resource/titleHints'

const raw: KnowledgeGraphData = {
  courseId: 91,
  graphVersion: 3,
  nodes: Array.from({ length: 8 }, (_, i) => ({
    id: i + 1,
    courseId: 91,
    nodeName: '主题' + (i + 1),
    status: 'CONFIRMED',
    level: 0,
  })),
  edges: Array.from({ length: 7 }, (_, i) => ({
    id: i + 1,
    sourceNodeId: i === 6 ? 8 : i + 1,
    targetNodeId: 7,
    relationType: i === 6 ? 'RELATED' : i % 2 ? 'PREREQUISITE' : 'PRECEDES',
  })),
}
const index = materialIndex(raw, 91)!
const pack = (
  id: number,
  knowledgeIds: number[],
  scope: TaggedMaterial['scope'] = '*',
  status: TaggedMaterial['status'] = 'published',
): TaggedMaterial => ({ id, classId: 91, knowledgeIds, scope, status, title: '资料' + id })

it('accepts only positive safe integer identifiers and rejects a mixed list as a whole', () => {
  expect(readKnowledgeIds('[3,3,4]')).toEqual([3, 4])
  for (const s of [
    null,
    undefined,
    '',
    '12',
    '[3,0]',
    '[3,-1]',
    '[1,1.5]',
    '[2,9007199254740992]',
    '[3,"4"]',
    '{}',
    '[2,',
  ]) {
    expect(readKnowledgeIds(s)).toEqual([])
  }
})
it('uses stable identifiers, course, room, confirmation and graph version to resolve a deep link', () => {
  const valid = { courseId: '91', classId: '92', v: '3', nodeId: '7' }
  expect(materialTarget(valid, index, [92]).node?.id).toBe(7)
  for (const invalid of [
    { courseId: '95' },
    { classId: '93' },
    { v: '4' },
    { nodeId: ['7', '7'] },
    { nodeId: '9' },
    { nodeId: null },
  ]) {
    expect(materialTarget({ ...valid, ...invalid }, index, [92]).error).toBeTruthy()
  }
  expect(materialIndex(raw, 98)).toBeUndefined()
  expect(
    materialIndex({ ...raw, nodes: raw.nodes.map((n) => ({ ...n, status: 'DRAFT' })) }, 91),
  ).toBeUndefined()
})
it('finds the exact minimum cover in a graph where greedy would require another file', () => {
  const files = [
    pack(10, [1, 2, 3, 4, 7]),
    pack(11, [1, 2, 5]),
    pack(12, [3, 4, 6, 7]),
    pack(13, [1, 2, 3, 4, 5, 6, 7], [93]),
    pack(14, [1, 2, 3, 4, 5, 6, 7], '*', 'draft'),
  ]
  const coverage = materialCoverage(index.graph, files, [92])
  const plan = materialPlan(index, coverage, 7)!
  expect(plan.materials.map((f) => f.id).sort()).toEqual([11, 12])
  expect(plan.topics.at(-1)).toBe(7)
  expect(plan.topics).toHaveLength(7)
  expect(plan.missing).toHaveLength(0)
  expect(
    materialPlan(index, materialCoverage(index.graph, files, [92, 93]), 7)!.materials.map((f) => f.id),
  ).toEqual([13])
  expect(materialCoverage(index.graph, files, []).byTopic.size).toBe(0)
})
it('checks proposed sets against exhaustive combinations on small synthetic catalogues', () => {
  let state = 5
  const random = () => (state = (state * 48271) % 2147483647)
  for (let run = 0; run < 120; run++) {
    const files = Array.from({ length: 7 }, (_, i) =>
      pack(
        i + 1,
        raw.nodes.filter(() => random() % 2).map((n) => n.id),
      ),
    )
    files[0].knowledgeIds.push(7)
    const result = materialPlan(index, materialCoverage(index.graph, files, [91]), 7)!
    const covered = (items: TaggedMaterial[]) =>
      new Set(items.flatMap((f) => f.knowledgeIds).filter((id) => id !== 8))
    const expected = covered(files)
    const minimum = Math.min(
      ...Array.from({ length: 128 }, (_, mask) => {
        const group = files.filter((_, i) => (mask & (1 << i)) !== 0)
        const topics = covered(group)
        return topics.size === expected.size ? group.length : Infinity
      }),
    )
    expect(result.materials).toHaveLength(minimum)
    expect(covered(result.materials)).toEqual(expected)
  }
})
it('uses the published topic index without rescanning a material for each matched point', () => {
  let reads = 0
  const handout = {
    ...pack(20, []),
    get knowledgeIds() {
      reads++
      return [1, 2, 3, 4, 5, 6, 7]
    },
  }
  const coverage = materialCoverage(index.graph, [handout], [92])
  expect(lessonPack(index, coverage, 7, '1,2,3,4,5,6,7')!.materials.map(f => f.id)).toEqual([20])
  expect(materialPlan(index, coverage, 7)!.materials.map(f => f.id)).toEqual([20])
  expect(reads).toBe(1)
})
it('keeps looking past the first complete pack and preserves the order of tied plans', () => {
  const rows = [
    pack(90, [1, 2, 3, 4], [93]), pack(89, [1, 2, 3, 4], '*', 'draft'),
    pack(80, [1, 2]), pack(79, [1, 3]), pack(78, [1, 4]), // first complete cover takes three
    pack(77, [1, 2, 3]), pack(76, [1, 2, 3]), pack(75, [1, 3, 4]),
  ]
  const coverage = materialCoverage(index.graph, rows, [92])
  const result = lessonPack(index, coverage, 4, '1,2,3,4')!
  expect(result.materials.map(file => file.id)).toEqual([78, 77])
  expect(result.exact).toBe(true)
})
it('still finds the optimum when a thousand distinct coverages cannot achieve the size bound', () => {
  const ids = Array.from({ length: 12 }, (_, i) => i + 1)
  const graph = materialIndex({
    ...raw, edges: [], nodes: ids.map(id => ({ ...raw.nodes[0], id, nodeName: '主题' + id })),
  }, 91)!
  // Every subset here includes topic 11, none covers 1–10 alone. Masks 511 and 512 suffice together.
  const rows = Array.from({ length: 999 }, (_, mask) =>
    pack(mask + 1, [...ids.slice(0, 10).filter((_, bit) => mask & (1 << bit)), 11]),
  )
  rows.push(pack(1000, [12]))
  const result = lessonPack(graph, materialCoverage(graph.graph, rows, [92]), 12, ids.join(','))!
  expect(result.exact).toBe(true)
  expect(result.materials).toHaveLength(3)
  expect(result.materials.at(-1)?.id).toBe(1000)
  expect(new Set(result.materials.flatMap(file => file.knowledgeIds))).toEqual(new Set(ids))
})
it('bases the exact limit on available lesson points and keeps first-file deduplication above it', () => {
  const ids = Array.from({ length: 17 }, (_, i) => i + 1)
  const graph = materialIndex({
    ...raw, edges: [], nodes: ids.map(id => ({ ...raw.nodes[0], id, nodeName: '主题' + id })),
  }, 91)!
  const rows = [
    pack(60, ids.slice(0, 10)), pack(59, ids.slice(0, 11)), pack(58, [12]),
    pack(57, [13], [93]), pack(56, ids.slice(0, 13)),
  ]
  const build = (files: TaggedMaterial[]) =>
    lessonPack(graph, materialCoverage(graph.graph, files, [92]), 17, ids.join(','))!
  const exact = build(rows.slice(0, 4))
  expect(exact.exact).toBe(true)
  expect(exact.materials.map(f => f.id)).toEqual([59, 58])
  expect(exact.missing).toEqual(ids.slice(12).map(id => '主题' + id))
  const fallback = build(rows)
  expect(fallback.exact).toBe(false)
  expect(fallback.materials.map(f => f.id)).toEqual([60, 59, 58, 56])
  expect(fallback.topics).toEqual(ids)
})
it('matches the minimum over every file subset for three lesson points with gaps and other-room files', () => {
  const topics = [3, 1, 2]
  for (let layout = 0; layout < 1 << 9; layout++) {
    const rows = [0, 1, 2].map(i => pack(i + 1, topics.filter((_, j) => layout & (1 << (3 * i + j)))))
    const visible = [...rows, pack(4, topics, [93]), pack(5, topics, '*', 'draft')]
    const result = lessonPack(index, materialCoverage(index.graph, visible, [92]), 3, '3,1,2')!
    const available = new Set(rows.flatMap(f => f.knowledgeIds))
    const minimum = Math.min(...Array.from({ length: 8 }, (_, mask) => {
      const files = rows.filter((_, i) => mask & (1 << i))
      const covered = new Set(files.flatMap(f => f.knowledgeIds))
      return covered.size === available.size ? files.length : Infinity
    }))
    expect(result.materials).toHaveLength(minimum)
    expect(new Set(result.materials.flatMap(f => f.knowledgeIds))).toEqual(available)
    expect(result.materials.every(f => rows.includes(f))).toBe(true)
    expect(result.missing).toEqual(topics.filter(id => !available.has(id)).map(id => '主题' + id))
  }
})
it('keeps unresolved prerequisites out of packages and never invents coverage for an unmatched target', () => {
  for (const from of [7, 99]) {
    const graph = materialIndex(
      {
        ...raw,
        edges: [...raw.edges, { id: 22, relationType: 'PRECEDES', sourceNodeId: from, targetNodeId: 1 }],
      },
      91,
    )!
    const result = materialPlan(graph, materialCoverage(graph.graph, [pack(12, [1, 7])], [92]), 7)!
    expect(result.invalid).toBe(true)
    expect(result.materials).toEqual([])
  }
  const missing = materialPlan(index, materialCoverage(index.graph, [pack(1, [1, 2])], [92]), 7)!
  expect(missing.materials).toEqual([])
  expect(missing.missing).toHaveLength(4)
})
it('counts only first and last links per room and mirrors the manual-link policy during quotation review', () => {
  const old = pack(1, [1, 2, 3], [91, 92])
  const files = [old, pack(2, [1, 2], [92]), pack(3, [3, 4], [91]), pack(4, [4, 5], '*', 'draft')]
  const ids = reviewedIds(
    old,
    { confirmed: [{ nodeId: 2 }, { nodeId: 3 }], hits: [{ nodeId: 2 }, { nodeId: 4 }] } as Edition,
    [1],
  )
  expect(ids).toEqual([1, 4])
  const changes = projectCoverage(index, files, [91, 92, 93], ids, [92], old.id)
  expect(changes.map((c) => [c.room, c.gained.map((n) => n.id), c.lost.map((n) => n.id)])).toEqual([
    [91, [], [1, 2]],
    [92, [4], [3]],
  ])
})
it('connects the shipped classroom example to visible versions without counting the draft', () => {
  const graph = materialIndex(sample, 91)!
  const files = management.resources.map((f) =>
    pack(
      f.id,
      readKnowledgeIds(f.knowledgeNodeIdsJson),
      readScope(f.edition, f.classId),
      f.edition.draft ? 'draft' : 'published',
    ),
  )
  const coverage = materialCoverage(graph.graph, files, [91])
  expect(coverage.focus).toBe(7)
  expect(coverage.count(7)).toBe(2)
  const recipe = materialPlan(graph, coverage, 7)!
  expect(recipe.materials.map((f) => f.id)).toEqual([13, 14])
  expect(recipe.topics).toContain(7)
  expect(recipe.missing.map((n) => n.nodeName)).toContain('表连接')
})
it('explains API and exact title matches without using descriptions, quoted content or duplicate names', () => {
  const graph = materialIndex(sample, 91)!
  const suggest = buildTitleHints(graph.graph)
  const terms = suggest('表连接入门', 'df.merge.py')
  expect(terms.map((t) => t.name)).toEqual(['表连接', '多键连接'])
  expect(terms.map((t) => t.reason)).toEqual(['标题同名', '文件名 · merge'])
  expect(suggest('KeyError', '课件.pdf')).toEqual([])
  const duplicate = materialIndex(
    {
      ...sample,
      nodes: [...sample.nodes, { ...sample.nodes[0], id: 911, nodeName: '表连接', nodeCode: 'other' }],
    },
    91,
  )!
  expect(buildTitleHints(duplicate.graph)('表连接入门', '课件.pdf')).toEqual([])
})
it('bounds fan-in, allowing a target-only set for larger imported neighbourhoods', () => {
  const ancestors = Array.from({ length: 13 }, (_, i) => ({ ...raw.nodes[0], id: i + 1 }))
  const graph = materialIndex(
    {
      ...raw,
      nodes: ancestors,
      edges: ancestors.slice(0, -1).map((n) => ({
        id: n.id,
        sourceNodeId: n.id,
        targetNodeId: 13,
        relationType: 'PRECEDES',
      })),
    },
    91,
  )!
  const files = [pack(12, [13]), pack(14, [3, 7, 9])]
  const plan = materialPlan(graph, materialCoverage(graph.graph, files, [91]), 13)!
  expect(plan.onlyTarget).toBe(true)
  expect(plan.topics).toEqual([13])
  expect(plan.materials.map((f) => f.id)).toEqual([12])
})

it('只对所选班预测替换影响，已发布兄弟版本也要纳入，独立资料仍能提供覆盖', () => {
  const files = [pack(11, [1, 2], [91]), pack(12, [2, 3], [92]), pack(13, [3], [92]), pack(14, [4], '*', 'draft')]
  const siblings = { ids: [11, 12, 14], replacing: true }
  const changes = projectCoverage(index, files, [91, 92], [4], [92], 11, siblings)
  expect(changes.map(c => [c.room, c.gained.map(n => n.id), c.lost.map(n => n.id)])).toEqual([[92, [4], [2]]])
  const edit = projectCoverage(index, files, [91, 92], [4], [92], 11, { ...siblings, replacing: false })
  expect(edit.map(c => [c.room, c.gained.map(n => n.id), c.lost.map(n => n.id)])).toEqual([
    [91, [], [1, 2]], [92, [4], [2]],
  ])
})

it('新版按 active 区分并行旧版，旧响应沿用替换标识，引文读取按班校验且不误用写入版本', () => {
  const a = { id: 11, revision: 1, version: 8, audience: ',91,', citationVersion: 5 }
  const b = { id: 12, revision: 2, version: 1, previousId: 11, audience: ',92,' }
  const query = { action: 'locate', courseId: '91', classId: '91', v: '3', nodeId: '1', resourceId: '11', edition: '1' }
  const active = { 11: { ...a, active: true }, 12: { ...b, active: true } }
  expect(citationRequest(query, index, [91, 92], active)).toMatchObject({ id: 11, revision: 1, version: 5 })
  expect(() => citationRequest({ ...query, classId: '92' }, index, [91, 92], active)).toThrow(/不可见/)
  expect(() => citationRequest(query, index, [91, 92], { 11: a, 12: b })).toThrow(/换版/)
  expect(readScope({ ...a, active: false }, 91)).toEqual([])
  expect(retiredEditionIds([{ ...b, active: false }, { ...a, active: true }])).toEqual(new Set([12]))
})
