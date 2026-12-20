import type { GraphInsight, InsightNode } from '../api/graphInsight'
import type { Index, Node } from './topology'
import { isCurrent, type Reach } from './insight'

export const routeTiming = { min: 10, max: 45, practice: 5, prerequisite: 2 } as const
const exactLimit = 16

interface ReviewScope {
  goals: Map<number, InsightNode>
  order: Node[]
  prerequisites: Node[]
  precedes: (a: number, b: number) => boolean
}

/** Include all confirmed ancestors. A direct edge to an unknown prerequisite invalidates the scope. */
export function reviewScope(index: Index, reach: Reach, report: GraphInsight): ReviewScope | string {
  if (report.partialNotebook) return '备课记录尚未核对完整，请先检查旧版设计或缺失的观察。'
  if (!isCurrent(report, report.courseId, report.classId, report.graphVersion, index))
    return '班级数据与图谱不一致，请先刷新。'
  if (!reach.order || !reach.precedes) return reach.reason
  const goals = new Map<number, InsightNode>()
  for (const row of report.nodes) {
    if (!row.needsPractice) continue
    if (!row.designs || !report.revision) return '复练记录缺少对应的已保存设计，暂时无法安排。'
    goals.set(row.nodeId, row)
  }
  if (!goals.size) return '还没有经独立复测核实的需复练记录。'

  const needed = new Set(goals.keys())
  for (const id of needed) {
    if (index.danglingPrior.has(id)) return '部分先修点已缺失，请检查关系后再安排。'
    for (const before of index.before.get(id) ?? []) {
      if (index.byId.get(before)?.status !== 'CONFIRMED') return '先修中包含未确认的知识点，请先核对图谱。'
      needed.add(before)
    }
  }
  const order = reach.order.filter((id) => needed.has(id)).map((id) => index.byId.get(id)!)
  return { goals, order, prerequisites: order.filter((n) => !goals.has(n.id)), precedes: reach.precedes }
}

/** Fixed order from the verified DAG. No text or per-student detail is transported. */
export function reviewSelection(report: GraphInsight, minutes: number, priors: Node[], skipped: number[]) {
  const taught = new Set(skipped)
  const flags = priors.map((n) => (taught.has(n.id) ? '1' : '0')).join('') || '0'
  return [report.classId, report.revision, minutes, flags].join('.')
}

interface Bundle {
  id: number
  minutes: number
  members: number[]
}
interface Choice {
  included: Set<number>
  minutes: number
  gain: number
  goals: number[]
}
const empty = (): Choice => ({ included: new Set(), minutes: 0, gain: 0, goals: [] })
const duration = (goal?: InsightNode) => (goal ? routeTiming.practice : routeTiming.prerequisite)

/** Price the union of prerequisite closures. Teacher exemptions remove just that step, never its ancestors. */
export function reviewBundles(scope: ReviewScope, taught: ReadonlySet<number>) {
  const bundles: Bundle[] = []
  const remaining = scope.order.filter((node) => scope.goals.has(node.id) || !taught.has(node.id))
  for (const id of scope.goals.keys()) {
    const members: number[] = []
    let minutes = 0
    for (const n of remaining) {
      if (id !== n.id && !scope.precedes(n.id, id)) continue
      minutes += duration(scope.goals.get(n.id))
      // Oversized bundles cannot fit, so keep just their price for the explanation.
      if (minutes <= routeTiming.max) members.push(n.id)
    }
    bundles.push({ id, minutes, members })
  }
  return { scope, bundles: bundles.sort((a, b) => a.id - b.id) }
}

function prefer(a: Choice, b: Choice) {
  if (a.gain !== b.gain) return a.gain > b.gain
  if (a.goals.length !== b.goals.length) return a.goals.length > b.goals.length
  if (a.minutes !== b.minutes) return a.minutes < b.minutes
  for (let i = 0; i < a.goals.length; i++) if (a.goals[i] !== b.goals[i]) return a.goals[i] < b.goals[i]
  return false
}

function choose(scope: ReviewScope, candidates: Bundle[], budget: number) {
  function include(base: Choice, bundle: Bundle) {
    if (base.included.has(bundle.id)) return
    let minutes = base.minutes,
      gain = base.gain
    const additions: number[] = []
    const goals: number[] = []
    for (const id of bundle.members) {
      if (base.included.has(id)) continue
      const target = scope.goals.get(id)
      minutes += duration(target)
      if (minutes > budget) return
      additions.push(id)
      if (target) {
        gain += target.needsPractice
        goals.push(id)
      }
    }
    return {
      minutes,
      gain,
      included: new Set([...base.included, ...additions]),
      goals: [...base.goals, ...goals].sort((a, b) => a - b),
    }
  }

  let best = empty()
  if (candidates.length <= exactLimit) {
    function visit(choice: Choice, next: number) {
      if (prefer(choice, best)) best = choice
      if (choice.minutes + routeTiming.practice > budget) return
      for (let pos = next; pos < candidates.length; pos++) {
        const proposal = include(choice, candidates[pos])
        if (proposal) visit(proposal, pos + 1)
      }
    }
    visit(best, 0)
    return best
  }

  // For larger sets compare two deterministic greedy passes. Reprice shared ancestors after each decision.
  for (const perMinute of [true, false]) {
    let current = empty()
    while (current.minutes + routeTiming.practice <= budget) {
      let winner: Choice | undefined
      for (const option of candidates) {
        const proposal = include(current, option)
        if (!proposal) continue
        if (!winner) {
          winner = proposal
          continue
        }
        const ratioDifference = perMinute
          ? (proposal.gain - current.gain) * (winner.minutes - current.minutes) -
            (winner.gain - current.gain) * (proposal.minutes - current.minutes)
          : 0
        if (ratioDifference > 0 || (!ratioDifference && prefer(proposal, winner))) winner = proposal
      }
      if (!winner) break
      current = winner
    }
    if (prefer(current, best)) best = current
  }
  return best
}

/** A read-only split for one target. Never infer mastery or mark the first session complete. */
export function splitReview(scope: ReviewScope, id: number, taught: ReadonlySet<number>, minutes: number) {
  if (
    !scope.goals.has(id) ||
    !Number.isInteger(minutes) ||
    minutes < routeTiming.min ||
    minutes > routeTiming.max
  )
    return []
  const blocks: { duration: number; nodes: Node[] }[] = []
  for (const n of scope.order) {
    if (n.id !== id && !scope.precedes(n.id, id)) continue
    const target = scope.goals.get(n.id)
    if (!target && taught.has(n.id)) continue
    const time = duration(target)
    let block = blocks.at(-1)
    if (!block || block.duration + time > minutes) {
      block = { duration: 0, nodes: [] }
      blocks.push(block)
    }
    block.duration += time
    block.nodes.push(n)
  }
  return blocks
}

export function scheduleReview(input: ReturnType<typeof reviewBundles>, budget: number) {
  if (!Number.isInteger(budget) || budget < routeTiming.min || budget > routeTiming.max)
    throw new RangeError(`回讲时长应为 ${routeTiming.min} 到 ${routeTiming.max} 分钟的整数`)
  const { scope, bundles } = input
  const candidates = bundles.filter((b) => b.minutes <= budget)
  const picked = choose(scope, candidates, budget)
  const names = new Map(scope.order.map((n) => [n.id, n.nodeName]))
  let elapsed = 0
  const steps = scope.order
    .filter((n) => picked.included.has(n.id))
    .map((n) => {
      const target = scope.goals.get(n.id)
      const start = elapsed
      elapsed += duration(target)
      const supports = picked.goals.filter((id) => scope.precedes(n.id, id)).map((id) => names.get(id)!)
      return { node: n, start, end: elapsed, target, supports }
    })
  const deferred = bundles
    .filter((b) => !picked.included.has(b.id))
    .map((b) => {
      const shared = steps.reduce(
        (sum, s) => sum + (scope.precedes(s.node.id, b.id) ? s.end - s.start : 0),
        0,
      )
      const extra = b.minutes - shared
      return { id: b.id, name: names.get(b.id)!, alone: b.minutes, extra, short: elapsed + extra - budget }
    })
    .sort((a, b) => a.short - b.short || a.id - b.id)
  return {
    steps,
    deferred,
    elapsed,
    goals: picked.goals.length,
    gain: picked.gain,
    exact: candidates.length <= exactLimit,
  }
}
