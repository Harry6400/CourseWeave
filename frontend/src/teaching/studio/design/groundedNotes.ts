import type { EvidenceSource, GroundedQuestion } from '../../api/grounding'
import { noteReference } from '../../flow/noteReference'
import { operationQuestions } from './operationQuestions'

export { citation } from '../../flow/noteReference'

// These are teacher discussion prompts, not model-generated answers or inferred claims about the text.
const patterns = [
  {
    test: /merge\s*\(|多键连接|双键连接|内连接|左连接/i,
    prompt: '根据引文，怎样选择匹配键？用两张各有两行的表逐一说明谁和谁配对。',
    expected: '能写出键及匹配行的编号，解释重复键如何影响输出行数。',
    variation: '只保留一个匹配字段，构造总行数相同但配对错误的反例。',
  },
  {
    test: /drop_duplicates\s*\(|duplicated\s*\(|去重/i,
    prompt: '引文里一行代表什么？两行只在一个字段上不同，应该合并还是分别保留？',
    expected: '能说明唯一性依据，给出保留的行及理由。',
    variation: '调换输入行序，再验证保留规则是否仍符合业务要求。',
  },
  {
    test: /groupby\s*\(|分组聚合/i,
    prompt: '按引文给出的分组思路，先手算每组记录数，再预测非空计数。',
    expected: '能逐行说明分组依据，区分行数、非空计数和去重计数。',
    variation: '让同组两条记录取相同值，再加入一条空值，比较三种计数。',
  },
  {
    test: /fillna\s*\(|dropna\s*\(|isna\s*\(|缺失值/i,
    prompt: '指出引文中处理缺失值的依据。补零和删除这条记录会如何影响平均值？',
    expected: '能用具体数据写出两种方法的分子和分母，说明各自的适用条件。',
    variation: '如果一列全部缺失，原来的处理方式还可靠吗？用断言验证。',
  },
]

export function localQuestion(source: EvidenceSource): GroundedQuestion {
  const exact = source.operation ? operationQuestions[source.operation] : undefined
  const match = exact ?? patterns.find(p => p.test.test(source.quote)) ?? patterns.find(p => p.test.test(source.topic))
  const step = source.quote.match(/[A-Za-z_]\w*(?:\.\w+)*(?=\s*\()/)?.[0] ?? source.topic
  return {
    key: source.key,
    prompt: match?.prompt ?? '对照引文，用一个最小输入说明「' + step + '」的作用。运行前先预测输出。',
    expected: match?.expected ?? '能指出原文依据，逐步解释关键数据的变化，并用一条断言核对。',
    variation: source.role === 'PREREQUISITE'
      ? '如果省略这一步，本次任务在哪种输入下会出错？用反例检验。'
      : match?.variation ?? '收起原文，换一组边界数据独立实现并说明测试结果。',
  }
}

export function formatNote(source: EvidenceSource, question: GroundedQuestion, generated: boolean) {
  return [
    ...noteReference(source, generated),
    '追问 · ' + question.prompt,
    '核对 · ' + question.expected,
    '变式 · ' + question.variation,
  ].join('\n')
}
