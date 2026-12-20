import { it, expect } from 'vitest'
import { indexGraph } from '../../src/teaching/graph/topology'
import { prerequisiteReach } from '../../src/teaching/graph/insight'
import { reviewBundles, reviewScope, scheduleReview, splitReview } from '../../src/teaching/graph/reviewRoute'
import type { GraphInsight } from '../../src/teaching/api/graphInsight'
import course from './courseSample.json'
import { example } from './graphExample'

function fixture(need: number[], relations: number[][], reverse = false) {
  const nodes = need.map((_, i) => ({ ...example.nodes[0], id: i + 1, nodeName: '主题' + (i + 1) }))
  const edges = relations.map(([a, b], i) => ({
    id: i + 1,
    sourceNodeId: a,
    targetNodeId: b,
    relationType: i % 2 ? 'PRECEDES' : 'PREREQUISITE',
  }))
  const report: GraphInsight = {
    courseId: 91,
    classId: 91,
    graphVersion: 3,
    revision: 8,
    partialNotebook: false,
    partialMaterials: false,
    nodes: need.map((n, i) => ({
      nodeId: i + 1,
      designs: 1,
      observed: n,
      needsPractice: n,
      quotes: 0,
      pending: 0,
      passed: 0,
    })),
  }
  if (reverse) {
    nodes.reverse()
    edges.reverse()
    report.nodes.reverse()
  }
  const graph = indexGraph(nodes, edges, [])
  return { graph, report }
}

function route(
  need: number[],
  relations: number[][],
  budget: number,
  skipped: number[] = [],
  reverse = false,
) {
  const { graph, report } = fixture(need, relations, reverse)
  const scope = reviewScope(graph, prerequisiteReach(graph), report)
  if (typeof scope === 'string') throw Error(scope)
  return scheduleReview(reviewBundles(scope, new Set(skipped)), budget)
}

it('shares a prerequisite across goals, excludes unrelated edges and preserves order through an exemption', () => {
  const report = fixture([0, 0, 0, 0, 0, 0, 1], []).report
  const graph = indexGraph(example.nodes, example.edges, [])
  const scope = reviewScope(graph, prerequisiteReach(graph), report)
  if (typeof scope === 'string') throw Error(scope)
  const plan = reviewBundles(scope, new Set())
  expect(scheduleReview(plan, 20).steps.map((s) => s.node.id)).toEqual([1, 2, 3, 4, 7])
  expect(scheduleReview(plan, 10).deferred).toEqual([
    { id: 7, name: '多键连接', alone: 13, extra: 13, short: 3 },
  ])
  expect(scheduleReview(reviewBundles(scope, new Set([1, 2])), 10).elapsed).toBe(9)
  const shared = route(
    [0, 0, 3, 4],
    [
      [1, 2],
      [2, 3],
      [2, 4],
    ],
    12,
    [2, 3],
  )
  expect(shared.steps.map((s) => s.node.id)).toEqual([1, 3, 4])
  expect(shared.steps[0].supports).toEqual(['主题3', '主题4'])
  expect(shared.elapsed).toBe(12)
  expect(shared.gain).toBe(7)
})

it('finds a better combination than the single heaviest target and prices only additional minutes', () => {
  const selected = route(
    [0, 0, 9, 6, 6],
    [
      [1, 2],
      [2, 3],
      [1, 4],
      [1, 5],
    ],
    12,
  )
  expect(selected.steps.map((s) => s.node.id)).toEqual([1, 4, 5])
  expect(selected.gain).toBe(12)
  expect(selected.deferred[0]).toMatchObject({ id: 3, alone: 9, extra: 7, short: 7 })
  const chained = route(
    [3, 1, 4],
    [
      [1, 2],
      [2, 3],
    ],
    15,
  )
  expect(chained.goals).toBe(3)
  expect(chained.elapsed).toBe(15)
  expect(chained.gain).toBe(8)
})

it('matches independent enumeration of all step subsets across deterministic small DAGs', () => {
  let seed = 417
  const next = () => (seed = (Math.imul(1664525, seed) + 1013904223) >>> 0)
  for (let trial = 0; trial < 38; trial++) {
    const n = 8,
      need = Array.from({ length: n }, () => next() % 6)
    need[n - 1] = 2
    const edges: number[][] = []
    for (let a = 1; a < n; a++) for (let b = a + 1; b <= n; b++) if (next() % 5 === 0) edges.push([a, b])
    const budget = 10 + (next() % 21)
    const plan = route(need, edges, budget)
    let optimum = [0, 0, 0]
    for (let mask = 1; mask < 1 << n; mask++) {
      const selected = (id: number) => !!(mask & (1 << (id - 1)))
      if (edges.some(([before, after]) => selected(after) && !selected(before))) continue
      let gain = 0,
        count = 0,
        cost = 0
      for (let id = 1; id <= n; id++)
        if (selected(id)) {
          const amount = need[id - 1]
          gain += amount
          count += amount ? 1 : 0
          cost += amount ? 5 : 2
        }
      if (cost > budget) continue
      if (
        gain > optimum[0] ||
        (gain === optimum[0] && (count > optimum[1] || (count === optimum[1] && cost < optimum[2])))
      )
        optimum = [gain, count, cost]
    }
    expect([plan.gain, plan.goals, plan.elapsed]).toEqual(optimum)
    expect(plan.exact).toBe(true)
  }
})

it('reports large-set heuristic mode and yields a reproducible bounded route across reordered inputs', () => {
  const need = Array.from({ length: 40 }, (_, i) => (i < 4 ? 0 : (i % 7) + 1))
  const edges = need.flatMap((_, i) => (i < 4 ? [] : [[(i % 4) + 1, i + 1]]))
  const result = route(need, edges, 25)
  expect(result.exact).toBe(false)
  expect(result.elapsed).toBeLessThanOrEqual(25)
  expect(result.deferred.every((row) => row.short > 0)).toBe(true)
  expect(route(need, edges, 25, [], true)).toEqual(result)
})

it('fails closed on a broken prerequisite, unconfirmed source, cycle, stale notebook or absent evidence', () => {
  for (const edges of [
    [
      [1, 2],
      [2, 1],
    ],
    [[3, 2]],
  ]) {
    const { graph, report } = fixture([0, 2], edges)
    expect(typeof reviewScope(graph, prerequisiteReach(graph), report)).toBe('string')
  }
  const { graph, report } = fixture([0, 1], [[1, 2]])
  const reach = prerequisiteReach(graph)
  expect(typeof reviewScope(graph, reach, { ...report, partialNotebook: true })).toBe('string')
  expect(typeof reviewScope(graph, reach, { ...report, nodes: [] })).toBe('string')
  graph.byId.get(1)!.status = 'DRAFT'
  expect(typeof reviewScope(graph, prerequisiteReach(graph), report)).toBe('string')
  for (const time of [9, 46, 10.4, NaN]) expect(() => route([1], [], time)).toThrow(RangeError)
})

it('previews a multi-session full-course route without skipping unverified topics', () => {
  const report = fixture([0, 0, 0, 0, 0, 0, 1], []).report
  const index = indexGraph(course.nodes, course.edges, [])
  const scope = reviewScope(index, prerequisiteReach(index), report)
  if (typeof scope === 'string') throw Error(scope)
  const bundles = reviewBundles(scope, new Set())
  const initial = scheduleReview(bundles, 20)
  expect(initial.deferred[0]).toMatchObject({ id: 7, alone: 31, short: 11 })
  const full = scheduleReview(bundles, 31)
  expect(full.elapsed).toBe(31)
  const sessions = splitReview(scope, 7, new Set(), 20)
  expect(sessions.map((s) => s.duration)).toEqual([20, 11])
  expect(sessions.flatMap((s) => s.nodes)).toEqual(full.steps.map((s) => s.node))
  expect(splitReview(scope, 7, new Set([7, scope.prerequisites[0].id]), 10).flatMap((s) => s.nodes)).toEqual(
    full.steps.slice(1).map((s) => s.node),
  )
  expect(scheduleReview(bundles, 20)).toEqual(initial)
  expect(splitReview(scope, 999, new Set(), 20)).toEqual([])
})
