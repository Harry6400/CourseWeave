import type { GraphInsight } from '../../api/graphInsight'
import { coach, type Answer, type Question } from '../../graph/coaching/coach'
import { isCurrent, prerequisiteReach } from '../../graph/insight'
import type { Index } from '../../graph/topology'
import { prepareBrief } from '../../workbench/classFocus'

export const firstQuestion = '我该先讲什么？'

export function courseEngine(index: Index, report: GraphInsight) {
  const valid =
    index.nodes.every((n) => n.status === 'CONFIRMED' && n.courseId === report.courseId) &&
    isCurrent(report, report.courseId, report.classId, report.graphVersion, index)
  if (!valid) return

  const ask = coach({ index, report, preview: false })
  const priority = (): Answer => {
    if (report.partialMaterials || report.partialNotebook) {
      return {
        title: '请先核对本班记录',
        basis: '当前资料或课堂记录不完整，暂不推荐优先顺序。仍可查先修和后续。',
        rows: [],
      }
    }
    const reach = prerequisiteReach(index)
    const brief = prepareBrief(index, report, reach)
    const focus = brief.rows[0]
    if (!focus) return ask({ text: '当前知识点' })
    if (focus.type === '建课') {
      const roots = brief.rows.filter(
        (r) => !index.before.get(r.node.id)?.length && !index.danglingPrior.has(r.node.id),
      )
      if (!roots.length || reach.reason)
        return {
          title: '请先核对先修关系',
          basis: reach.reason || '当前没有可确认的教学起点。',
          rows: [],
        }
      const root = roots[0].node
      return {
        title: '可从「' + root.nodeName + '」开始',
        basis: '暂缺本班教学记录。以下知识点未标记先修，按可达后续数量优先推荐。请结合学生基础确认。',
        rows: roots.map(({ node, reach }) => ({ node, why: '后续可达 ' + reach + ' 个知识点' })),
        focus: root.id,
        design: [root.id],
      }
    }
    return {
      title: focus.node.nodeName + ' · ' + focus.title,
      basis: focus.why,
      rows: [...new Set(index.before.get(focus.node.id) ?? [])].map((id) => ({
        node: index.byId.get(id)!,
        why: '建议先核对这项先修',
      })),
      focus: focus.node.id,
      design: [focus.node.id],
      tip: '优先查看已核实复练，再看待复测和待核对记录。同类建议优先覆盖更多后续点。',
    }
  }
  let suggestion: Answer | undefined
  return (question: Question): Answer => {
    const text = question.text.trim().replace(/[？?。]+$/, '')
    if (
      /^(?:请问|本班|这节课|下节课|我|今天|我们|现在|备课|该|应该|建议)*先(?:教|讲|学)(?:什么|哪一课|哪个知识点)$/.test(
        text,
      )
    ) {
      return (suggestion ??= priority())
    }
    // A classroom citation and a node's own description are distinct sources.
    if (
      /^(?:哪些|哪里|哪儿|什么地方|还有哪些).{0,10}(?:缺|没有|未关联|没).{0,4}(?:引文|资料|材料|课件)/.test(
        text,
      )
    )
      return ask({ text: '哪些点缺资料' })
    const follow = /^(?:它的?|那它的?|还有)?(先修|后续|资料|出处|复测|引文)(?:呢|有哪些)?$/.exec(text)
    return ask({ ...question, text: follow && question.context != null ? '它的' + follow[1] : text })
  }
}
