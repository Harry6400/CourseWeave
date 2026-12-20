import { matcher, normal } from '../../graph/coaching/match'
import { indexGraph, type Node } from '../../graph/topology'
import type { CourseResource } from '../../api/resources'
import { readKnowledgeIds } from '../../resource/materialPath'
import { differentiate } from '../feedback/differentiation'
import { dimensions, type Draft, type Notebook, type attachments } from '../lesson'
import { pickedExamples } from './lessonExamples'

export type EditorTarget =
  | 'topics'
  | 'version'
  | 'attachments'
  | 'title'
  | 'statement'
  | 'goal'
  | 'probes'
  | 'policy'
  | 'time'
export type LessonIssue = { field: EditorTarget; message: string }

/** The navigation hint and the handoff button share one set of local checks. */
export function lessonReview(d: Draft, selected: Node[], chosen: CourseResource[], version: number) {
  const issues: LessonIssue[] = []
  const warn = (field: EditorTarget, message: string) => issues.push({ field, message })
  if (d.graphVersion !== version) warn('version', '请核对最新图谱')
  if (!selected.length) warn('topics', '至少选择一个已确认知识点')
  else if (selected.length !== d.knowledgeNodeIds.length || selected.length > 100)
    warn('topics', '请移除重复或失效的选点，最多 100 个')
  if (chosen.length !== d.resourceIds.length || chosen.length > 50)
    warn('attachments', '请移除重复或失效的附件，最多 50 份')
  else if (d.type === 'VIDEO' && !chosen.some((f) => f.resourceType === 'VIDEO'))
    warn('attachments', '需要视频附件')
  else if (d.type === 'READING' && !chosen.length) warn('attachments', '需要阅读材料')
  if (!d.title.trim()) warn('title', '给任务一个简短的标题')
  if (!d.goal.trim()) warn('goal', '写明学生完成后能独立做什么')
  if (!d.statement.trim()) warn('statement', '补充学生能看见的要求和验收方式')
  if (!d.probes.trim() || d.probes.length > 16000) warn('probes', '填写教师追问，最多 16,000 字')
  if (!d.aiPolicy.trim()) warn('policy', '补充本次 AI 使用约定')
  if (!d.startAt || !d.dueAt || d.startAt >= d.dueAt) warn('time', '设置有效起止时间')
  return issues
}

/** Keep the course vocabulary and evidence local. Text hints require teacher selection. */
export function conceptFinder(nodes: Node[]) {
  const confirmed = nodes.filter((n) => n.status === 'CONFIRMED')
  const match = matcher(indexGraph(confirmed, [], []))
  const labels = new Map(confirmed.map((n) => [n.id, n]))
  const names = new Map<string, number>()
  const cached = new Map<string, Node[]>()
  for (const node of confirmed) {
    const key = normal(node.nodeName)
    names.set(key, (names.get(key) ?? 0) + 1)
  }
  return (draft: Draft, files: CourseResource[]) => {
    const hints = new Map<number, { node: Node; rank: number; reason: string }>()
    function suggest(node: Node, rank: number, reason: string) {
      if (names.get(normal(node.nodeName)) !== 1 || (hints.get(node.id)?.rank ?? 0) >= rank) return
      hints.set(node.id, { node, rank, reason })
    }
    const text = normal([draft.title, draft.goal, draft.statement].join('\n'))
    for (const node of confirmed) {
      const name = normal(node.nodeName)
      if (name.length >= 2 && /[\p{Script=Han}]/u.test(name) && text.includes(name))
        suggest(node, 100, '题面直接提到')
    }

    for (const file of files) {
      for (const id of readKnowledgeIds(file.knowledgeNodeIdsJson)) {
        const point = labels.get(id)
        if (point) suggest(point, 85, '附件「' + file.fileName + '」已关联')
      }
    }
    // Ignore common substrings and weak semantic matches. Several API aliases may map to one call.
    const calls = text.match(/\b[a-z_][a-z_0-9]{2,50}\b/g) ?? []
    for (const term of [...new Set(calls)].slice(0, 8)) {
      if (!cached.has(term)) {
        if (cached.size >= 32) cached.clear()
        cached.set(
          term,
          match(term)
            .hits.filter((hit) => hit.score >= 84)
            .slice(0, 8)
            .map((hit) => hit.node),
        )
      }
      for (const node of cached.get(term)!) suggest(node, 80, '检出 ' + term + '，可关联')
    }
    return [...hints.values()].sort((a, b) => b.rank - a.rank || a.node.id - b.node.id)
  }
}

/** Report the marginal coverage of an optional attachment. Never match ambiguous filenames. */
export function lessonMaterials(
  files: CourseResource[],
  draft: Draft,
  flags: ReturnType<typeof attachments>,
) {
  const chosen = new Set(draft.resourceIds)
  const targets = new Set(draft.knowledgeNodeIds)
  const covered = new Set<number>()
  const byName = new Map<string, CourseResource[]>()
  const related = files.flatMap((file) => {
    const name = file.fileName.toLowerCase()
    const same = byName.get(name) ?? []
    same.push(file)
    byName.set(name, same)
    const ids = readKnowledgeIds(file.knowledgeNodeIdsJson).filter((id) => targets.has(id))
    if (chosen.has(file.id)) for (const id of ids) covered.add(id)
    return ids.length ? [{ file, ids }] : []
  })
  for (const flag of flags) {
    const found = byName.get(flag.file.toLowerCase())
    if (found?.length === 1 && !chosen.has(found[0].id))
      return {
        covered,
        related,
        candidate: found[0],
        reason: '要求第 ' + flag.index + ' 行提到「' + flag.file + '」，本班有同名附件。',
      }
  }
  const video = draft.type === 'VIDEO' && !files.some((f) => chosen.has(f.id) && f.resourceType === 'VIDEO')
  const ranked = related
    .flatMap(({ file, ids }) => {
      if (chosen.has(file.id) || (video && file.resourceType !== 'VIDEO')) return []
      const gain = ids.filter((id) => !covered.has(id)).length
      return gain || video ? [{ file, gain }] : []
    })
    .sort((a, b) => b.gain - a.gain || a.file.id - b.file.id)
  const best = ranked[0]
  const reason = best
    ? '「' +
      best.file.resourceTitle +
      '」' +
      (best.gain ? '可再覆盖 ' + best.gain + ' 个选点。' : '可作为视频任务附件。')
    : ''
  return { covered, related, candidate: best?.file, reason }
}

/** Use only verified independent retests for this exact task. Prior observations choose the probe, never a grade. */
export function retestPriority(book: Notebook, nodes: Node[], selected: Node[]) {
  const task = book.draft.title
  if (!task.trim() || !book.observations.length || !selected.length) return
  const observed = new Set(book.observations.filter((r) => r.task === task).map((r) => r.topic))
  const priorities = selected
    .flatMap((node) => {
      if (!observed.has(node.nodeName)) return []
      const { students, conflict } = differentiate(book, nodes, task, node.nodeName)
      if (conflict) return []
      const verified = students.filter((s) => s.status === '独立通过' || s.status === '独立需练习')
      const practice = verified.filter((s) => s.status === '独立需练习')
      if (!verified.length) return []
      const weak = dimensions
        .map((name, i) => ({ name, i, count: practice.filter((s) => s.levels[i] === '需练习').length }))
        .sort((a, b) => b.count - a.count)[0]
      return [{ node, verified: verified.length, need: practice.length, weak: weak.count ? weak : undefined }]
    })
    .sort((a, b) => b.need - a.need || b.verified - a.verified)
  const first = priorities[0]
  if (!first) return
  const { node, weak, need } = first
  const example = pickedExamples(nodes, [node.id])[0]
  const questions = [
    '挑出决定结果的一步。省略这一步后，哪个输入最先出错？解释原因。',
    '用最小样例覆盖每项输入和输出。哪一条要求还没有对应的测试？',
    '只改一个输入，把普通样例变成边界反例。先预测，再写一条能识别错误的断言。',
    '两份结果看起来一样，怎么确认每条记录都正确？给出能区分它们的证据。',
    '收起提示，改用一组新输入独立完成，再解释如何验证。',
  ]
  const prompt = need
    ? '【' +
      node.nodeName +
      ' · ' +
      (weak?.name ?? '独立迁移') +
      '】' +
      [example?.transfer, questions[weak?.i ?? 4]].filter(Boolean).join(' ')
    : ''
  return { ...first, prompt }
}
