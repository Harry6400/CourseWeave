import type { Cue } from '../lesson'
import { topics, type Input, type TopicId } from './catalog'
import { trace, type Trace } from './traces'

// Candidate inputs change one cell, retaining the operation and all unaffected data.
function* edits(topic: TopicId, input: Input) {
  const first = input.first.split(/[,，]/).map((s) => s.trim().toUpperCase())
  const second = input.second.split(/[,，]/).map((s) => s.trim().toUpperCase())
  const vary = function* (field: 'first' | 'second', candidates: string[]) {
    const rows = field === 'first' ? first : second
    for (let i = rows.length - 1; i >= 0; i--) {
      for (const value of new Set(candidates)) {
        if (value === rows[i]) continue
        const changed = rows.slice()
        changed[i] = value
        yield { ...input, [field]: changed.join(', ') }
      }
    }
  }
  if (topic === 'alias') {
    yield* vary('second', [first[1], '4', '0', '8'])
    // Assigning an alias always shares mutations. Change the binding to test that explanation.
    for (const mode of ['ref', 'copy', 'deep']) {
      if (mode === input.mode) continue
      const replacement = Number(first[1]) === 7 ? '6' : '7'
      const n = Number(second[0]) === 3 ? '4' : '3'
      yield { ...input, mode, second: [n, replacement].join(', ') }
    }
  } else if (topic === 'loop') {
    yield* vary('first', ['0', '3', '-2'])
    if (first.length < 6) yield { ...input, first: [...first, '1'].join(', ') }
    if (first.length === 1) yield { ...input, first: '3, -2' }
  } else if (topic === 'group') {
    yield* vary('first', [...first, ...first.map((r) => r[0] + '-'), 'A1', 'B2', 'C3'])
    if (first.length === 1) {
      yield { ...input, first: first[0][1] === '-' ? 'A2, A2' : [first[0], first[0]].join(', ') }
    } else if (input.mode === 'unique' && first.every((row) => row[1] === '-')) {
      // With no known ID, changing one row cannot distinguish count from nunique.
      yield { ...input, first: [first[0][0] + '1', first[0][0] + '1', ...first.slice(2)].join(', ') }
    }
  } else {
    const rows = [...first, ...second]
    const candidates = [...rows, ...rows.map((r) => (r[0] === 'A' ? 'B' : 'A') + r[1]), 'A1', 'B2']
    yield* vary('second', candidates)
    yield* vary('first', candidates)
  }
}

/** Search bounded alternatives. A previous miss becomes a hypothesis, never a label about a learner. */
export function challenge(topic: TopicId, current: Input, prediction?: number, recent: string[] = []) {
  const sample = trace(topic, current)
  let bestScore = -1
  let best: Input | undefined
  for (const candidate of edits(topic, current)) {
    const result = trace(topic, candidate)
    const code = result.code.join('\n')
    if (code === sample.code.join('\n')) continue
    const discriminating = result.first !== sample.first
    // Prefer a different outcome, then try the predicted checkpoint, avoiding repeated code.
    const score =
      Number(discriminating) * 8 +
      Number(!recent.includes(code)) * 4 +
      Number(discriminating && result.first === prediction) * 2 +
      Number(current.mode === candidate.mode)
    if (score > bestScore) {
      best = candidate
      bestScore = score
    }
  }
  if (!best) throw Error('没有找到不同的输入。')
  return best
}

export function describeChanges(topic: TopicId, before: Input, after: Input) {
  const split = (value: string) =>
    value
      .toUpperCase()
      .split(/[,，]/)
      .map((v) => v.trim())
  const changes: string[] = []
  for (const field of ['first', 'second'] as const) {
    const was = split(before[field])
    split(after[field]).forEach((value, i) => {
      if (was[i] === value) return
      const label =
        topic === 'join'
          ? (field === 'first' ? 'L' : 'R') + (i + 1)
          : topic === 'alias'
            ? i
              ? '替换值'
              : '追加值'
            : '第 ' + (i + 1) + (topic === 'group' ? ' 行' : ' 笔')
      changes.push(label + ' ' + (was[i] === undefined ? '新增 ' : was[i] + ' → ') + value)
    })
  }
  if (before.mode !== after.mode) {
    const option = topics[topic].options.find(([value]) => value === after.mode)
    if (option) changes.push('改用' + option[1])
  }
  return changes.join('，')
}

export function explanation(trace: Trace & { first: number }) {
  return trace.first ? '首次分歧在' + trace.steps[trace.first - 1].label : '各步观察结果始终一致'
}

export function narration(result: Trace): Cue[] {
  // Students see only the lines reached so far. Ask for the comparison once both methods are visible.
  const prompts = {
    join: [
      '今天核对行程和告警。先想一下，什么情况下两条记录才能配对？',
      '请说出一条线路在同一天出现多次时，这两个字段能否区别不同告警。',
      '按行程出现的次序标成 L1、L2 等。第一行的线路和日期分别是什么？',
      '给告警从上到下标上 R1、R2 等。相同键能否代表不同事件？',
      ...(result.code.length === 8 ? ['写下去重后保留的原始行号。你用什么依据保留其中一条？'] : []),
      '只用日期匹配，逐一列出每条行程能找到的告警行号。',
      result.question,
      '先报两种结果的行数，再核对每对行号。怎样设计一个仅数行数无法识别的反例？',
    ],
    loop: [
      '哪几笔数量会抵消？先手算清单的总和。',
      '写下两个变量进入循环前的值。',
      '每一轮都按列表原来的顺序取数。第一轮 n 是多少？',
      '不要跳过中间过程。先列出每一轮的 a。',
      result.question,
      '只看最后一次打印是否足够？试着换一笔数量，再回头核对两种写法。',
    ],
    alias: [
      ...(result.code.length === 6 ? ['这个模块能帮我们复制哪一层数据？'] : []),
      '画一个外层列表与两个内层列表，给每个对象一个编号。',
      '补上 y 的位置和连线。两边的对象编号是否一样？',
      '把新值写进第一个内层列表。y 能看到它吗？',
      result.question,
      '解释原地修改和替换整个列表的区别。换一种复制方式再预测一次。',
    ],
    group: [
      '今天要数的是记录数、有效编号数还是不同编号数？',
      '圈出缺失编号和疑似重复编号。哪些记录属于同一线路？',
      '什么决定组别？组与组之间是否应该共用一个编号集合？',
      '逐行统计第一种方法的结果。遇到空值或重复记录时会怎样？',
      result.question,
      '选择一个业务场景，解释为什么使用其中一种统计。如何核实缺失的编号？',
    ],
  }
  return result.code.map((code, index) => ({ code, caption: prompts[result.visual.kind][index] }))
}
