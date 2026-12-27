import { kinds, questionTypes, roles, tasks, type Detail, type Kind, type Proposal, type Question, type Packet } from './api'
import type { KnowledgeGraphData } from '../api/knowledge'

export function blankQuestion(): Question {
  return { stem: '', type: 'SHORT', options: [], answer: '', analysis: '', points: 0, knowledgeNodeIds: [],
    source: '教师自拟', selected: false, reviewNote: '' }
}

export function blank(kind: Kind, classId: number, graphVersion: number): Proposal {
  return { kind, title: '', classId, graphVersion, description: '', taskType: kind === 'TASK' ? 'HOMEWORK' : undefined,
    knowledgeNodeIds: [], sources: [], questions: kind === 'PAPER' ? [blankQuestion()] : [],
    aiPolicy: '先独立预测，再用工具核对。标出工具建议和自己的修正。', probe: '撤去提示，独立完成一个条件有变化的例子并解释原因。',
    minutes: kind === 'PAPER' ? 20 : undefined, share: false, expiresOn: '' }
}

const key = (s: string) => s.normalize('NFKC').trim().toLowerCase().replace(/\s+/g, ' ')
export function inspect(q: Question, valid: Set<number>) {
  const reasons = []
  if (q.reviewNote?.trim()) reasons.push(q.reviewNote.trim())
  if (!q.stem.trim()) reasons.push('缺题干')
  if (!q.answer.trim()) reasons.push('缺答案')
  if (!q.source.trim()) reasons.push('缺来源')
  if (!Number.isFinite(q.points) || q.points <= 0 || q.points > 1000 || Math.abs(Math.round(100 * q.points) - 100 * q.points) > 1e-6)
    reasons.push('分值待核')
  if (!q.knowledgeNodeIds.length || q.knowledgeNodeIds.some(id => !valid.has(id))) reasons.push('请选择本课正式知识点')
  if (q.type === 'SINGLE' || q.type === 'MULTIPLE') {
    const answer = q.answer.toUpperCase().replace(/[,，、\s]/g, '')
    const opts = q.options.map(o => key(o).replace(/^[a-j][.、:)]\s*/, ''))
    if (opts.length < 2 || opts.length > 10 || opts.some(o => !o) || new Set(opts).size !== opts.length)
      reasons.push('选项不足、留空或重复')
    if ((q.type === 'SINGLE' ? answer.length !== 1 : answer.length < 2)
        || new Set(answer).size !== answer.length || [...answer].some(c => !'ABCDEFGHIJ'.slice(0, opts.length).includes(c)))
      reasons.push('答案和选项不符')
  }
  return [...new Set(reasons)]
}

export function summarize(rows: Question[], valid: Set<number>) {
  const byStem = new Map<string, number[]>()
  rows.forEach((row, index) => {
    const k = key(row.stem)
    if (k) byStem.set(k, [...(byStem.get(k) ?? []), index])
  })
  const items = rows.map((q, index) => {
    const group = byStem.get(key(q.stem)) ?? []
    const others = group.filter(i => i !== index)
    const duplicate = others.some(i => rows[i]!.selected)
    const conflict = others.some(i => key(rows[i]!.answer) !== key(q.answer) || key(JSON.stringify(rows[i]!.options)) !== key(JSON.stringify(q.options)))
    const issues = inspect(q, valid)
    if (duplicate) issues.push('同题已有入选版本')
    return { index, q, issues, others, conflict, ready: !issues.length && !others.length }
  })
  const chosen = items.filter(item => item.q.selected)
  const total = chosen.reduce((sum, item) => sum + Math.round((Number(item.q.points) || 0) * 100), 0) / 100
  const estimate = chosen.reduce((sum, item) => sum + (item.q.estimatedMinutes || 0), 0)
  const unknown = chosen.filter(item => !item.q.estimatedMinutes).length
  return { items, chosen, total, estimate, unknown, unresolved: items.filter(item => item.issues.length || item.others.length) }
}

export function approvalIssue(p: Proposal, graph: KnowledgeGraphData) {
  const valid = new Set(graph.nodes.filter(n => n.status === 'CONFIRMED').map(n => n.id))
  if (p.graphVersion !== graph.graphVersion) return '图谱已变更，请核对新版本'
  if (!p.title.trim()) return '请填写标题'
  if (p.kind === 'MEMO' && !p.description.trim()) return '请补充教学经验'
  if (p.kind === 'COURSE' && !p.sources.some(s => s.text.trim() && !['HISTORY', 'DEFERRED'].includes(s.role))) return '请至少选用一条本期材料'
  if (p.kind === 'TASK') {
    if (!p.description.trim()) return '请填写任务说明'
    if (!p.knowledgeNodeIds.length || p.knowledgeNodeIds.some(n => !valid.has(n))) return '任务需要本课有效知识点'
  }
  if (p.kind === 'PAPER') {
    const { chosen, estimate } = summarize(p.questions, valid)
    if (!p.minutes || estimate > p.minutes) return '预计作答时间超过限时'
    if (!chosen.length) return '请先选择要采用的题目'
    if (chosen.some(item => item.issues.length)) return '已选题目中还有未解决的问题'
  }
  if (['PAPER', 'TASK'].includes(p.kind) && (!p.probe.trim() || !p.aiPolicy.trim())) return '请补全 AI 规则和独立检验'
  return ''
}

function isTextList(v: unknown): v is string[] { return Array.isArray(v) && v.every(n => typeof n === 'string') }
function isIds(v: unknown): v is number[] { return Array.isArray(v) && v.every(n => Number.isSafeInteger(n) && n > 0) }

// Never pass an arbitrary imported object to the view or API. Review all fields in a local buffer first.
export function fromPreview(input: unknown, graph: KnowledgeGraphData, classes: number[]) {
  const data = input as { schema: string; courseId: number; requestId: string; proposal: Proposal }
  const p = data?.proposal
  if (data?.schema !== 'wenshu.preview.v1' || data.courseId !== graph.courseId || !p ||
      !Object.hasOwn(kinds, p.kind) || !classes.includes(p.classId) ||
      !Number.isSafeInteger(p.graphVersion) || p.graphVersion < 0 || p.share ||
      !/^cli-[a-f0-9]{64}$/.test(data.requestId)) throw Error('请使用本课程开放班级的 CLI 预览文件。')
  const result = blank(p.kind, p.classId, p.graphVersion)
  if (!isTextList([p.title, p.description ?? '', p.probe ?? '', p.aiPolicy ?? '', p.expiresOn ?? '']) ||
      !isIds(p.knowledgeNodeIds ?? []) || !Array.isArray(p.questions ?? []) || !Array.isArray(p.sources ?? []))
    throw Error('预览内容不完整。')
  result.title = p.title
  result.description = p.description ?? ''
  result.knowledgeNodeIds = p.knowledgeNodeIds ?? []
  result.probe = p.probe ?? ''
  result.aiPolicy = p.aiPolicy ?? ''
  result.expiresOn = p.expiresOn ?? ''
  if (p.kind === 'TASK') {
    if (!p.taskType || !Object.hasOwn(tasks, p.taskType)) throw Error('任务类型无效。')
    result.taskType = p.taskType
  }
  if (p.kind === 'PAPER') {
    if (!p.questions?.length || p.questions.length > 100 || !Number.isInteger(p.minutes) ||
        p.minutes! < 1 || p.minutes! > 300) throw Error('请核对题数和时长。')
    result.minutes = p.minutes
    result.questions = p.questions.map(q => {
      if (!q || !Object.hasOwn(questionTypes, q.type) || !isIds(q.knowledgeNodeIds) || !isTextList(q.options) ||
          !isTextList([q.stem, q.source, q.answer, q.analysis, q.reviewNote ?? '']) ||
          !Number.isFinite(q.points) || typeof q.selected !== 'boolean') throw Error('预览中有格式不完整的题目。')
      return { type: q.type, stem: q.stem, options: q.options, analysis: q.analysis, points: q.points,
        answer: q.answer, source: q.source, knowledgeNodeIds: q.knowledgeNodeIds, selected: q.selected,
        reviewNote: q.reviewNote ?? '', estimatedMinutes: Number.isInteger(q.estimatedMinutes) ? q.estimatedMinutes : undefined }
    })
  }
  if (p.kind === 'COURSE') {
    if (!p.sources?.length || p.sources.length > 2000) throw Error('请核对材料片段数。')
    result.sources = p.sources.map(s => {
      if (!s || !Object.hasOwn(roles, s.role) || !isTextList([s.text, s.source, s.location, s.fingerprint]) ||
          !/^[a-f0-9]{64}$/.test(s.fingerprint) || /[/\\]/.test(s.source)) throw Error('材料出处格式不符。')
      return { source: s.source, role: s.role, text: s.text, location: s.location, fingerprint: s.fingerprint }
    })
  }
  return { requestId: data.requestId, proposal: result }
}

export function verifyPacket(packet: Packet, brief: boolean, { header, proposal }: Detail) {
  if (header.state !== 'APPROVED' || !header.referenceId || packet.published !== false ||
      packet.draftId !== header.id || packet.revision !== header.revision ||
      packet.courseId !== header.courseId || packet.classId !== header.classId || packet.graphVersion !== header.graphVersion ||
      (!brief && packet.referenceId !== header.referenceId) ||
      packet.title !== proposal.title || packet.taskType !== proposal.taskType || packet.aiPolicy !== proposal.aiPolicy ||
      !isIds(packet.knowledgeNodeIds) || !packet.knowledgeNodeIds.length ||
      packet.knowledgeNodeIds.length !== proposal.knowledgeNodeIds.length ||
      packet.knowledgeNodeIds.some((id, i) => id !== proposal.knowledgeNodeIds[i]) ||
      packet.schema !== (brief ? 'wenshu.learning-brief.v1' : 'wenshu.teacher-candidate.v1'))
    throw Error('交接包与已采用的班级、版次或内容不一致，请刷新核对。')
  if (brief) {
    const { schema, published, draftId, revision, courseId, classId, knowledgeNodeIds, graphVersion, learningGoals, taskType, title, aiPolicy, independentCheck } = packet
    if (!isTextList([title, aiPolicy, taskType, independentCheck]) || !isTextList(learningGoals) ||
        learningGoals.length !== knowledgeNodeIds.length)
      throw Error('学习要求格式异常，请核对知识点与公开内容。')
    return { schema, published, draftId, revision, courseId, classId, knowledgeNodeIds, graphVersion, learningGoals, taskType, title, aiPolicy, independentCheck }
  }
  return packet
}
