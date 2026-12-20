import type { EvidenceReport } from '../../api/studio'
import type { Draft } from '../lesson'
import { dimensions } from '../lesson'
import cards from '../../graph/pythonCards.json'

type Criterion = EvidenceReport['dimensions'][number]
type Scope = Pick<EvidenceReport,'courseId'|'classId'|'task'|'revision'|'knowledgeNodeId'|'graphVersion'|'topic'>

const guides: Record<string, { goal:string; probe:string }> = {
  原理解释: {
    goal: '用自己的话解释关键步骤，并预测其中一步改变后的输出。',
    probe: '先遮住输出，逐行追踪一组输入。哪一步决定了结果？删掉这一步会影响什么？',
  },
  功能完整性: {
    goal: '逐项列出输入约束、预期输出与验收用例，找出遗漏的要求。',
    probe: '把要求拆成可单独验证的条件。已有样例覆盖了哪些？给漏掉的一项补上测试。',
  },
  边界测试: {
    goal: '构造一个正常用例和一个边界反例，并用断言验证两次预测。',
    probe: '只改变一项输入，构造正常样例能通过、边界样例会失败的情况。哪条断言能抓住错误？',
  },
  可靠性判断: {
    goal: '用最小反例检验一条解法建议，说明它适用的条件。',
    probe: '一份解法通过了样例。找一个能区分它和另一种解法的输入，说出采用或放弃它的证据。',
  },
  独立迁移: {
    goal: '撤去提示，在新情境中独立实现同一思路并说明验证方法。',
    probe: '收起参考答案，换一组输入独立实现。哪些步骤能沿用，哪些要改？如何验证？',
  },
}

export function inScope(report: EvidenceReport, scope: Scope) {
  return report.schema === 'courseweave.teaching.evidence.v1' &&
    report.courseId === scope.courseId && report.classId === scope.classId &&
    report.revision === scope.revision && report.graphVersion === scope.graphVersion &&
    report.task === scope.task && report.knowledgeNodeId === scope.knowledgeNodeId && report.topic === scope.topic
}

// LearningEvidence has already kept each alias's newest observation for this task and topic.
// The two aggregates do not tell us which individual had a particular outcome.
export function nextLesson(report: EvidenceReport) {
  const { all, topic } = report
  const verified = all.passed + all.needsPractice
  const rows = dimensions.map(name => report.dimensions.find(row => row.name === name))
  const valid = (r: Criterion | undefined): r is Criterion => !!r &&
    [r.practice, r.shown, r.unknown].every(n => Number.isInteger(n) && n >= 0) &&
    r.practice + r.shown + r.unknown === all.people
  const statuses = [all.passed, all.needsPractice, all.notScheduled, all.pending, all.absent, all.blank, all.unverified]
  if (!rows.every(valid) || all.people < 1 || statuses.some(n => !Number.isInteger(n) || n < 0) ||
      statuses.reduce((a,b) => a+b,0) !== all.people) return

  // Equal counts keep the order of the five classroom criteria.
  const peak = (key:'practice'|'unknown') => rows.reduce((a,b) => b[key] > a[key] ? b : a)
  const practice = peak('practice'), unknown = peak('unknown')
  let focus = '独立迁移'
  let action: string, reason: string
  if (all.needsPractice) {
    action = '分组复练，再独立验证'
    reason = '已有独立复测结论的 '+verified+' 人中，'+all.needsPractice+' 人仍需练习。'
    if (practice.practice) {
      focus = practice.name
      reason += '原观察中「'+focus+'」需练习人数最多，可从这里选例。请核对两组记录是否对应。'
    }
  } else if (!verified && practice.practice) {
    focus = practice.name
    action = '用反例回讲，再撤去提示'
    reason = '原观察中「'+focus+'」需练习 '+practice.practice+' / '+all.people+' 人，人数最多。尚无独立复测结论。'
  } else if (verified < all.people || unknown.unknown) {
    action = '先补齐证据'
    const next = all.unverified ? '先核对 '+all.unverified+' 份待确认作答。'
      : all.absent + all.blank ? '为缺席或未答的 '+(all.absent+all.blank)+' 人保留补测机会。'
      : all.notScheduled ? '为尚未安排的 '+all.notScheduled+' 人准备独立变式。'
      : '已有 '+all.pending+' 人待复测，按原计划收集作答。'
    reason = verified < all.people
      ? '独立复测已核实 '+verified+' / '+all.people+' 人。'+next
      : '已有独立复测结论，但仍有单项能力缺少观察。'
    if (unknown.unknown) {
      focus = unknown.name
      reason += '原观察中「'+focus+'」待核实 '+unknown.unknown+' / '+all.people+' 人。'
    }
  } else {
    action = '换情境检验迁移'
    reason = '本次有观察的 '+all.people+' 人均已独立通过同点复测。可改一项约束，再检查能否迁移。'
  }
  const guide = guides[focus]
  const card = cards.find(c=>c.topic === topic)
  const goal = '围绕「'+topic+'」，'+guide.goal
  const probes = [
    '「'+topic+'」'+focus+' · '+guide.probe,
    ...(card ? [
      ...(card.code.includes('pd.') ? ['import pandas as pd'] : []),
      card.code, card.question, '变式 · '+card.transfer,
    ] : ['变式 · 更换输入和任务情境，独立作答后用一个反例检验。']),
    '核对 · 先记录预测与理由，再运行验证。记录撤去提示后的独立表现。',
  ].join('\n')
  return { action, reason, focus, verified, goal, probes }
}

export type LessonSuggestion = NonNullable<ReturnType<typeof nextLesson>>

export function additions(draft: Draft, id:number, plan:LessonSuggestion) {
  const goals = new Set(draft.goal.split('\n').map(line=>line.trim()).filter(Boolean))
  const addGoal = !goals.has(plan.goal)
  const addProbe = !draft.probes.includes(plan.probes)
  const addTopic = !draft.knowledgeNodeIds.includes(id)
  const appended = (text:string, extra:string) => text && !text.endsWith('\n') ? text+'\n'+extra : text+extra
  const goal = addGoal ? appended(draft.goal,plan.goal) : draft.goal
  const probes = addProbe ? appended(draft.probes,plan.probes) : draft.probes
  const knowledgeNodeIds = addTopic ? [...draft.knowledgeNodeIds,id] : draft.knowledgeNodeIds
  let problem = ''
  if (!addTopic && !addGoal && !addProbe) problem = '当前草稿已包含这组建议。'
  else if (knowledgeNodeIds.length > 100) problem = '当前草稿的知识点将超过 100 个，请先整理。'
  else if (addGoal && goals.size >= 40) problem = '覆盖矩阵已有 40 项目标，请先整理。'
  else if (goal.length > 16000 || probes.length > 16000) problem = '追加后目标或追问将超过 16000 字，请先整理。'
  return { patch: { goal, probes, knowledgeNodeIds }, addTopic, addGoal, addProbe, problem }
}
