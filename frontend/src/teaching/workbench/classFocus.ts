import type { GraphInsight, InsightNode } from '../api/graphInsight'
import type { FocusAction } from '../flow/actionRoute'
import type { Index } from '../graph/topology'
import { noConclusion, projectInsight, type Reach } from '../graph/insight'
export { actionRoute } from '../flow/actionRoute'

const stages = ['复练', '待复测', '待核对', '补观察', '补引文', '备课', '迁移', '建课', '核实范围'] as const
type Stage = (typeof stages)[number]

function stage(row: InsightNode, snapshot: GraphInsight): Stage {
  if (snapshot.partialNotebook) return '核实范围'
  if (row.needsPractice) return '复练'
  if (row.pending) return '待复测'
  if (noConclusion(row)) return '待核对'
  if (row.designs && !row.observed && !snapshot.partialNotebook) return '补观察'
  if (row.designs && !row.quotes && !snapshot.partialMaterials) return '补引文'
  if (row.quotes && !row.designs && !snapshot.partialNotebook) return '备课'
  if (row.passed && !snapshot.partialNotebook) return '迁移'
  if (!snapshot.partialMaterials && !snapshot.partialNotebook) return '建课'
  return '核实范围'
}

function instruction(row: InsightNode, type: Stage): {
  title: string
  why: string
  button: string
  action: FocusAction
} {
  const verified = row.needsPractice + row.passed
  switch (type) {
    case '复练':
      return {
        title: '用一个反例再练一次',
        why:
          '已核实的 ' +
          verified +
          ' 人次独立复测中，' +
          row.needsPractice +
          ' 人次仍需练习。先查看原观察，再选一道能区分解法的变式。',
        button: '查看复测证据',
        action: 'evidence',
      }
    case '待复测':
      return {
        title: '安排一次独立作答',
        why: '有 ' + row.pending + ' 人次已安排、待复测。先核对原任务，再换一组输入，请学生独立解释结果。',
        button: '核对复测安排',
        action: 'retests',
      }
    case '待核对':
      return {
        title: '补齐独立验证证据',
        why: '还有 ' + noConclusion(row) + ' 人次没有明确复测结论。请核对未安排、缺席、未答和待核实的记录。',
        button: '查看证据汇总',
        action: 'evidence',
      }
    case '补观察':
      return {
        title: '从一次预测开始',
        why: '已有 ' + row.designs + ' 份设计关联这里。请学生在运行前预测结果并说明理由，再记录课堂观察。',
        button: '登记课堂观察',
        action: 'observations',
      }
    case '补引文':
      return {
        title: '给设计补一段讲解',
        why: '当前设计已用到这个知识点，本班还没有对应的已确认引文。请在资源页核对讲义或视频中的出处。',
        button: '核对教学资源',
        action: 'resources',
      }
    case '备课':
      return {
        title: '用确认过的材料备课',
        why:
          '本班有 ' + row.quotes + ' 条可引用的原文。把知识点带入任务设计，点击「从本班资料备课」挑选追问。',
        button: '带入本班设计',
        action: 'append',
      }
    case '迁移':
      return {
        title: '换个情境验证迁移',
        why: '已有 ' + verified + ' 人次通过独立复测。换用不同业务数据，请学生重新选择方法并说明理由。',
        button: '查看复测证据',
        action: 'evidence',
      }
    case '建课':
      return {
        title: '从先修关系安排讲解',
        why: '这个知识点还没有关联本班设计。先明确学生要独立完成什么，再准备一个能验证理解的最小例子。',
        button: '带入本班设计',
        action: 'append',
      }
    case '核实范围':
      return {
        title: '先核实材料和记录',
        why: '本次只读到部分资料或课堂记录。请核对图谱版本与可见范围，暂时无法判断这里是否缺少教学内容。',
        button: '打开班级视角',
        action: 'graph',
      }
  }
}

/** Evidence takes priority, with distinct downstream reach only breaking ties within a group. */
export function prepareBrief(index: Index, snapshot: GraphInsight, reach: Reach) {
  const projected = projectInsight(index, snapshot, reach, 'retest')
  const rows = projected.ranked.map((item) => {
    const type = stage(item.record, snapshot)
    return { ...item, type, ...instruction(item.record, type) }
  })
  if (snapshot.partialNotebook) rows.sort((a, b) => a.node.id - b.node.id)
  else rows.sort(
    (a, b) =>
      stages.indexOf(a.type) - stages.indexOf(b.type) ||
      (b.reach ?? 0) - (a.reach ?? 0) ||
      b.weight - a.weight ||
      a.node.id - b.node.id,
  )
  return {
    rows,
    byId: new Map(rows.map((row) => [row.node.id, row])),
    hasGaps: snapshot.partialNotebook || snapshot.partialMaterials,
    practiced: rows.filter((r) => r.record.needsPractice > 0).length,
    pending: rows.filter((r) => r.record.pending > 0).length,
    sourced: rows.filter((r) => r.record.quotes > 0).length,
    designed: rows.filter((r) => r.record.designs > 0).length,
  }
}

export type Brief = ReturnType<typeof prepareBrief>
export type Focus = Brief['rows'][number]
