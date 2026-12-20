import { h } from 'vue'
import type { LocationQuery } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { getGraphInsight } from '../api/graphInsight'
import type { Draft } from '../studio/lesson'
import { isCurrent, prerequisiteReach } from './insight'
import { indexGraph, type Node, type Edge } from './topology'
import { reviewScope, reviewBundles, reviewSelection, routeTiming, scheduleReview } from './reviewRoute'
import cards from './pythonCards.json'

// One goal is mandatory. All remaining time could be spent on distinct prerequisites.
// A positive safe integer uses at most 16 decimal digits plus a comma.
const maxTopicsLength =
  (1 + Math.floor((routeTiming.max - routeTiming.practice) / routeTiming.prerequisite)) * 17 - 1

interface Input {
  query: LocationQuery
  courseId: number
  room: { id: number; className: string }
  version: number
  revision: number
  nodes: Node[]
  edges: Edge[]
  draft: Draft
  signal: AbortSignal
  current: () => boolean
}

function teacherNotes(plan: ReturnType<typeof scheduleReview>, minutes: number) {
  const timeline = ['【本班回讲 · ' + plan.elapsed + ' / ' + minutes + ' 分钟】']
  const questions: string[] = []
  for (const [i, step] of plan.steps.entries()) {
    const name = step.node.nodeName.trim().replace(/\s+/g, ' ')
    const label = i + 1 + '. ' + name
    timeline.push(label + ' · ' + step.start + '–' + step.end + ' 分钟 · ' + (step.target ? '复练' : '先修'))
    const card = cards.find((c) => c.topic === name)
    if (card) {
      questions.push(
        [
          label + '　' + card.question,
          card.code,
          '核对　' + card.why,
          ...(step.target ? ['变式　' + card.transfer] : []),
        ].join('\n'),
      )
    } else {
      questions.push(
        label +
          '　' +
          (step.target
            ? '换一组边界输入，独立写出实现并预测结果。用哪条断言能发现错误？'
            : '举一个最小例子说明这个先修条件。省略它会怎样影响后面的步骤？'),
      )
    }
  }
  const prerequisite = questions.some((q) => q.includes('pd.')) ? '\n示例约定　import pandas as pd' : ''
  return [timeline.join('\n'), '【教师追问】' + prerequisite, ...questions].join('\n\n')
}

/** All titles, questions and ordering are rebuilt from the authenticated graph and the current notebook. */
export async function confirmReview(input: Input) {
  const { query, courseId, room, version, revision, nodes, edges, draft, signal, current } = input
  const { map, v, topics, review, classId } = query
  if (
    !current() ||
    map !== String(courseId) ||
    classId !== String(room.id) ||
    v !== String(version) ||
    draft.graphVersion !== version ||
    typeof topics !== 'string' ||
    topics.length > maxTopicsLength ||
    typeof review !== 'string' ||
    review.length > 4040 ||
    !/^[1-9]\d{0,15}\.[1-9]\d{0,15}\.\d{2}\.[01]{1,4000}$/.test(review)
  ) {
    throw Error('invalid review')
  }
  const [roomId, sourceRevision, budget, mask] = review.split('.')
  const minutes = Number(budget)
  if (
    roomId !== classId ||
    sourceRevision !== String(revision) ||
    minutes < routeTiming.min ||
    minutes > routeTiming.max ||
    nodes.some((n) => n.courseId !== courseId || !Number.isSafeInteger(n.id) || n.id <= 0)
  )
    throw Error('stale review')
  const index = indexGraph(nodes, edges, [])
  const reach = prerequisiteReach(index)
  const original = draft.probes
  const selected = draft.knowledgeNodeIds.join(',')
  async function rebuild() {
    const { data } = await getGraphInsight(courseId, room.id, version, signal)
    if (
      !current() ||
      original !== draft.probes ||
      selected !== draft.knowledgeNodeIds.join(',') ||
      draft.graphVersion !== version ||
      !isCurrent(data, courseId, room.id, version, index) ||
      data.revision !== revision
    )
      throw Error('class changed')
    const scope = reviewScope(index, reach, data)
    if (typeof scope === 'string') throw Error(scope)
    const taught = scope.prerequisites.filter((_, i) => mask[i] === '1')
    const ids = taught.map((n) => n.id)
    if (reviewSelection(data, minutes, scope.prerequisites, ids) !== review) throw Error('invalid scope')
    const plan = scheduleReview(reviewBundles(scope, new Set(ids)), minutes)
    const ordered = plan.steps.map((s) => s.node.id)
    if (!ordered.length || topics !== ordered.join(',')) throw Error('route changed')
    return { taught, ordered, notes: teacherNotes(plan, minutes) }
  }

  const result = await rebuild()
  const knowledgeNodeIds = [...new Set([...draft.knowledgeNodeIds, ...result.ordered])]
  if (knowledgeNodeIds.length > 100 || !knowledgeNodeIds.every((id) => index.byId.has(id)))
    throw Error('invalid selection')
  const probes = [original, result.notes].filter(Boolean).join('\n\n')
  const disabled = original.includes(result.notes)
    ? '原稿已有这段回讲，将只追加知识点。'
    : probes.length > 16000
      ? '追加后教师追问超过 16,000 字，本次只能追加知识点。'
      : ''
  let include = false
  const message = h('div', { style: 'overflow-wrap:anywhere' }, [
    h('strong', '#' + room.id + ' ' + room.className + ' · 图谱 V' + version + ' · 备课记录 V' + revision),
    h(
      'div',
      {
        style:
          'margin:10px 0;padding:12px;border-radius:9px;background:#eef8f5;color:#204a45;max-height:min(43dvh,340px);overflow:auto',
      },
      [
        h('pre', { style: 'font:inherit;white-space:pre-wrap;margin:0' }, result.notes),
        result.taught.length > 0 && h('p', '已讲先修　' + result.taught.map((n) => n.nodeName).join('、')),
      ],
    ),
    disabled
      ? h('p', disabled)
      : h('label', { style: 'cursor:pointer;display:flex;gap:6px;align-items:center;font-weight:600' }, [
          h('input', {
            type: 'checkbox',
            style: 'accent-color:#107d71',
            'aria-label': '同时追加回讲步骤与教师追问',
            onChange: (e: Event) => {
              include = (e.target as HTMLInputElement).checked
            },
          }),
          '同时追加回讲步骤与教师追问',
        ]),
    h('small', '保留已有选点和原追问。仅修改本班编辑区，核对后再保存。'),
  ])
  const approved = await ElMessageBox.confirm(message, '从图谱带入回讲', {
    confirmButtonText: '追加到本班设计',
    cancelButtonText: '保持原稿',
    closeOnClickModal: false,
  }).then(
    () => true,
    () => false,
  )
  if (!approved || !current()) return
  // The teacher may have left the preview open while another tab saved the notebook.
  if ((await rebuild()).notes !== result.notes) throw Error('preview changed')
  return { knowledgeNodeIds, probes: include && !disabled ? probes : original }
}
