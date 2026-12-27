import type { Header, Outcome } from './api'
import { stages } from './api'
import { blank, blankQuestion } from './review'

type Focus = 'collect' | 'missing' | 'multiple' | 'both' | 'transfer' | 'inspect'

export function focusFor(o: Outcome): Focus {
  if (o.assessed === 0 || o.assessed * 2 < o.enrolled) return 'collect'
  const other = o.assessed - o.correct - o.missedRepeat - o.missedUnmatched
  if (other > Math.max(o.missedUnmatched, o.missedRepeat)) return 'inspect'
  if (!o.missedUnmatched && !o.missedRepeat) return other ? 'inspect' : 'transfer'
  if (o.missedUnmatched === o.missedRepeat) return 'both'
  return o.missedUnmatched > o.missedRepeat ? 'missing' : 'multiple'
}

export function nextLesson(o: Outcome, topic: string) {
  const focus = focusFor(o)
  const isJoin = /左(?:外)?连接|多表匹配|重复(?:连接)?键|left\s+join/i.test(topic)
  const prompt = isJoin ? {
    missing:'遮住明细表，先圈出左表中不能丢的记录。右表完全为空时，结果还有几行？',
    multiple:'保留同一订单的两笔有效退款。先给每笔编号，再指出只取首笔会丢哪一条。',
    both:'用一单没有退款、另一单有两笔退款的例子，分别检查左表覆盖和有效配对。',
    transfer:'先不补讲。改用借阅记录，再增加同一册的第二次借阅，检查解释能否迁移。',
    collect:'先匿名收一次逐行预测。可判断人数不足全班一半，未回应者的理解程度仍未知。',
    inspect:'其他错误较多，先看两份解释。分清是认错连接键、算错行数，还是使用了不同口径。',
  }[focus] : (focus === 'collect' ? '先收一份不带提示的预测。可判断人数不足全班一半。'
       : '从原题取一个关键条件。请学生预测改变它的后果，核对理由后再决定是否补讲。')
  return {
    focus, isJoin, prompt,
    rule:'可判断人数未过半时先收证据。人数足够时按主要错误选例，这是备课建议。',
    opening: o.stage === 'GUIDED' ? '先撤去提示，收一次独立预测。' : '先让每个人写下预测和理由，暂不公布答案。',
    check:isJoin ? '换成书册与借阅记录，独立列出结果并给出一个能推翻错误解法的输入。'
      : '换一种输入，独立完成同一目标。保留预测、解释和检验结果。',
  }
}

// A derived proposal is local until explicitly saved. No learner answer or aggregate count is copied.
export function makeRetest(o: Outcome, h: Header, topic: string) {
  const plan=nextLesson(o,topic)
  if (!plan.isJoin || !h.referenceId || o.referenceId!==h.referenceId || h.revision!==o.draftRevision ||
      o.classId!==h.classId || o.courseId!==h.courseId || o.graphVersion!==h.graphVersion ||
      h.state!=='APPROVED') throw Error('请先核对本轮来源与采用版次。')
  const p=blank('PAPER',o.classId,o.graphVersion)
  p.title='独立复测 · 书册和借阅'
  p.description='书册表每册一行。借阅表每次借阅一行。按册号左连接，逐笔保留有效借阅。'
  p.aiPolicy='本轮独立作答，不提供代码或模型提示。完成后再交换验证方法。'
  p.probe='先按册号逐笔列出，再请学生说明怎样检查书册覆盖和借阅次数。'
  p.minutes=5
  const source='教学变式 · 草稿 #'+h.id+' V'+h.revision+' · '+stages[o.stage]+' '+o.roundId
  const item = { ...blankQuestion(), source, selected:true, knowledgeNodeIds:[o.knowledgeNodeId] }
  p.questions=[
    {...item,stem:'甲、乙、丙三册分别有 0、2、1 条借阅。乙的编号为 21 和 22，丙为 31。依次列出完整的册号与借阅编号配对。',
     points:4,estimatedMinutes:2,answer:'甲与空值，乙与 21，乙与 22，丙与 31。共四行。',analysis:'按实际配对给分，每列对一行得 1 分。只报行数不能说明保留了哪一行。'},
    {...item,stem:plan.focus==='multiple'
      ? '把乙的借阅再增加一笔 23。若程序只取每册首笔，哪几笔会消失？怎样设计检查？'
      : '若借阅表变为空，哪些书册仍出现在结果里？程序按连接后的每组行数统计借阅次数，能否使用？请给反例并修正。',
     points:6,estimatedMinutes:3,
     answer:plan.focus==='multiple'?'会丢乙的 22 和 23。逐册核对每个有效借阅编号都出现且只出现一次，再查未借的书册是否保留。'
       :'三册都在，借阅编号都为空。按行数会各算 1 次，应统计非空借阅编号或先分组计数、合并后在数据完整时补零。',
     analysis:'给出可核对的结果、解释错误原因、给出能复查的修正方法，各 2 分。'},
  ]
  return p
}
