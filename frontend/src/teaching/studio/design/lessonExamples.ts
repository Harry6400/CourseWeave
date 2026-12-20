import cards from '../../graph/pythonCards.json'
import type { Cue, Draft } from '../lesson'
import type { KnowledgeNodeRecord } from '../../api/knowledge'

type Example = (typeof cards)[number]
const bank = new Map(cards.map((card) => [card.topic, card]))

// Course authors may reuse a name. Only link unambiguous, confirmed concepts, in the teacher's order.
export function pickedExamples(nodes: KnowledgeNodeRecord[], ids: number[]) {
  const keyed = new Map(nodes.map((node) => [node.id, node]))
  const names = new Map<string, number>()
  for (const n of nodes) {
    const name = n.nodeName.trim()
    names.set(name, (names.get(name) ?? 0) + 1)
  }
  return [...new Set(ids)].flatMap((id) => {
    const node = keyed.get(id)
    if (node?.status !== 'CONFIRMED') return []
    const name = node.nodeName.trim()
    const item = bank.get(name)
    return item && names.get(name) === 1 ? [item] : []
  })
}

export function exampleCode(item: Example) {
  return (
    (item.code.includes('pd.') && !/import pandas as pd/.test(item.code) ? 'import pandas as pd\n' : '') +
    item.code
  )
}

// Separate the prompt and the instructor's notes. No teacher answer fields go into the task body.
export function lessonSeed(item: Example) {
  return {
    title: item.topic + ' · 预测与独立验证',
    goal: '能在运行前预测「' + item.topic + '」示例的结果，解释关键操作，并用一组新输入检验自己的判断。',
    statement: [
      item.question,
      exampleCode(item),
      '先独立写下预测及理由，再运行并记录差异。',
      item.transfer,
      '提交修改后的代码、实际结果和一条能验证判断的测试。',
    ].join('\n\n'),
    probes: ['预期输出', item.result, '判断依据', item.why, '独立变式', item.transfer].join('\n'),
  }
}
export type Seed = ReturnType<typeof lessonSeed>
export function vacantFields(draft: Draft, item: Example) {
  const all = lessonSeed(item)
  return (Object.keys(all) as (keyof Seed)[]).filter((key) => !draft[key].trim())
}

export function lectureSteps(item: Example): Cue[] {
  // Preserve every original line when a worked example is longer than a single cue.
  const parts: string[] = []
  for (const line of exampleCode(item).split('\n')) {
    const previous = parts.at(-1)
    if (previous === undefined || previous.length + line.length + 1 > 240) parts.push(line)
    else parts[parts.length - 1] = previous + '\n' + line
  }
  return [
    ...parts.map((code, i) => ({
      code,
      caption:
        i === parts.length - 1
          ? item.question + ' 先说出你的预测和依据。'
          : '先看输入和变量。请指出会影响「' + item.topic + '」结果的条件。',
    })),
    {
      code:
        '# 预期输出\n' +
        item.result
          .split('\n')
          .map((s) => '# ' + s)
          .join('\n'),
      caption: item.why,
    },
    { code: '# 独立验证', caption: item.transfer },
  ]
}
