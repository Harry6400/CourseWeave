import type { Input, TopicId } from './catalog'

type Visual =
  | { kind: 'join'; left: string[]; right: string[] }
  | { kind: 'loop'; values: number[] }
  | { kind: 'alias'; sharedOuter: boolean; sharedInner: boolean }
  | { kind: 'group'; rows: string[]; lines: string[] }

export interface Frame {
  label: string
  lines: number[]
  values: [string, string]
  // Compare the observable at this checkpoint, not a line number or an implementation detail.
  different: boolean
  note: string
  pair?: [boolean, boolean]
  groups?: [number[], number[]]
  lists?: [number[][], number[][]]
}

export interface Trace {
  visual: Visual
  code: string[]
  question: string
  methods: [string, string]
  steps: Frame[]
  followUp: string
  initial?: Frame
}

function tokens(raw: string, max: number) {
  if (raw.length > 80) throw Error('输入过长，请精简示例。')
  const pieces = raw.trim().split(/\s*[,，]\s*/)
  if (pieces.some((p) => !p) || pieces.length > max) throw Error('请用逗号分隔，填 1 至 ' + max + ' 项。')
  return pieces
}

function numbers(raw: string, two = false) {
  const parts = tokens(raw, two ? 2 : 6)
  if (two && parts.length !== 2) throw Error('初值和改动各需两个整数。')
  return parts.map((text) => {
    if (!/^-?\d{1,2}$/.test(text)) throw Error('只接受 −99 至 99 的整数。')
    return Number(text)
  })
}

function records(raw: string, max: number, allowMissing = false) {
  const pattern = allowMissing ? /^[A-C][1-9-]$/ : /^[A-C][1-9]$/
  return tokens(raw, max).map((text) => {
    const row = text.toUpperCase()
    if (!pattern.test(row)) throw Error('请按示例填写，如 A1 或 B2。')
    return row
  })
}

function list(values: number[]) {
  return '[' + values.join(', ') + ']'
}

function pairs(rows: string[]) {
  return '[' + rows.map((r) => '("' + r[0] + '", ' + (r[1] === '-' ? 'None' : r[1]) + ')').join(', ') + ']'
}

function join({ first, second, mode }: Input): Trace {
  const left = records(first, 3)
  const right = records(second, 4)
  const dedup = mode === 'dedup'
  const steps: Frame[] = []
  let a = 0,
    b = 0
  // Enumerate original row pairs so that duplicates can be traced even when the keys coincide.
  left.forEach((trip, i) =>
    right.forEach((alarm, j) => {
      const removed = dedup && right.indexOf(alarm) !== j
      const day = trip[1] === alarm[1]
      const keepA = !removed && day
      const keepB = trip === alarm
      a += Number(keepA)
      b += Number(keepB)
      const note = removed
        ? '甲只保留同键的 R' +
          (right.indexOf(alarm) + 1) +
          '。' +
          (keepB ? '乙仍会匹配这条告警。两条原始记录可能是不同事件。' : '这条告警也不符合乙要求的两个键。')
        : !day
          ? '日期不同，两个方法都跳过这一对。'
          : keepB
            ? '线路和日期都相同，两个方法都保留这一对。'
            : '日期相同，线路不同。甲保留了这对跨线路记录，乙排除它。'
      steps.push({
        label: 'L' + (i + 1) + ' × R' + (j + 1),
        lines: [dedup ? 6 : 5, dedup ? 7 : 6],
        values: [a + ' 行', b + ' 行'],
        pair: [keepA, keepB],
        different: keepA !== keepB,
        note,
      })
    }),
  )
  return {
    visual: { kind: 'join', left, right },
    code: [
      'import pandas as pd',
      'keys = ["line", "day"]',
      'L = pd.DataFrame(' + pairs(left) + ', columns=keys)',
      'R = pd.DataFrame(' + pairs(right) + ', columns=keys)',
      ...(dedup ? ['U = R.drop_duplicates(keys)'] : []),
      'a = L.merge(' + (dedup ? 'U' : 'R') + ', on="day")',
      'b = L.merge(R, on=keys)',
      'print(len(a), len(b))',
    ],
    methods: [dedup ? '甲 · 去重后按日' : '甲 · 按日', '乙 · 线路和日期'],
    question: '按左表逐行、右表从上到下核对。哪一对原始记录首次只有一种方法保留？',
    steps,
    followUp: steps.some((s) => s.different)
      ? a === b
        ? '两种输出行数相同。请各举一对只在甲、只在乙出现的记录。'
        : '请找出被漏掉或错配的来源行，再用行号检验修正后的结果。'
      : '本例配对一致。只改一条告警的线路，怎样让两个方法产生不同结果？',
  }
}

function loop({ first }: Input): Trace {
  const values = numbers(first)
  let a = 0
  const steps = values.map((n, i): Frame => {
    const previous = a
    a += n
    return {
      label: '第 ' + (i + 1) + ' 轮',
      lines: [4, 5],
      values: [String(a), String(n)],
      different: a !== n,
      note:
        '甲把 ' +
        previous +
        ' 加上 ' +
        (n < 0 ? '(' + n + ')' : n) +
        ' 得到 ' +
        a +
        '。乙把一元正号作用于 n，直接赋值为 ' +
        n +
        '。',
    }
  })
  return {
    visual: { kind: 'loop', values },
    code: [
      'changes = ' + list(values),
      'a = b = 0',
      'for n in changes:',
      '    a += n',
      '    b = +n',
      'print(a, b)',
    ],
    methods: ['甲 · a += n', '乙 · b = +n'],
    question: '每轮结束都看一次 a 和 b。哪一轮第一次出现不同的值？',
    steps,
    followUp: '若最后打印的两个数相同，能否断定两段逻辑等价？试着只改第一笔数量。',
  }
}

function alias({ first, second, mode }: Input): Trace {
  const [u, v] = numbers(first, true)
  const [append, replace] = numbers(second, true)
  const sharedOuter = mode === 'ref'
  const sharedInner = mode !== 'deep'
  const x = [[u], [v]]
  const y = sharedOuter ? x : sharedInner ? x.slice() : x.map((row) => row.slice())
  const snapshot = (label: string, line: number, note: string): Frame => {
    const a = JSON.stringify(x),
      b = JSON.stringify(y)
    return {
      label,
      lines: [line],
      values: [a, b],
      different: a !== b,
      note,
      lists: [x.map((row) => row.slice()), y.map((row) => row.slice())],
    }
  }
  const offset = sharedInner ? 0 : 1
  const initial = snapshot('准备', 2 + offset, '')
  x[0].push(append)
  const one = snapshot(
    '追加后',
    3 + offset,
    sharedInner
      ? 'x 和 y 的第一个位置指向同一个内层列表。追加时，两边都能看到新值。'
      : '两个内层列表各自独立。向 x 的第一个列表追加，只改变 x。',
  )
  x[1] = [replace]
  const two = snapshot(
    '替换后',
    4 + offset,
    sharedOuter
      ? 'x 和 y 指向同一个外层列表。替换第二个位置后，两边都能看到新列表。'
      : '只改了 x 外层列表的第二个位置，y 仍指向原来的列表。' +
          (replace === v ? '值相同也可能来自不同对象。' : ''),
  )
  return {
    visual: { kind: 'alias', sharedOuter, sharedInner },
    code: [
      ...(sharedInner ? [] : ['from copy import deepcopy']),
      'x = [[' + u + '], [' + v + ']]',
      'y = ' + (sharedOuter ? 'x' : sharedInner ? 'x.copy()' : 'deepcopy(x)'),
      'x[0].append(' + append + ')',
      'x[1] = [' + replace + ']',
      'print(x, y)',
    ],
    methods: ['变量 x', '变量 y'],
    question: '比较两个列表的内容。哪一次改动后 x 和 y 首次不相等？',
    initial,
    steps: [one, two],
    followUp: '若要让修改内层列表只影响 x，应该怎样创建 y？用 is 验证外层和内层对象。',
  }
}

function group({ first, mode }: Input): Trace {
  const rows = records(first, 6, true)
  const lines = [...new Set(rows.map((r) => r[0]))]
  const unique = mode === 'unique'
  const total = lines.map(() => 0)
  const valid = lines.map(() => 0)
  const seen = lines.map(() => new Set<string>())
  const steps = rows.map((row, i): Frame => {
    const k = lines.indexOf(row[0])
    const missing = row[1] === '-'
    const duplicate = seen[k].has(row[1])
    total[k]++
    if (!missing) {
      valid[k]++
      seen[k].add(row[1])
    }
    const a = unique ? valid : total
    const b = unique ? seen.map((s) => s.size) : valid
    const note = missing
      ? unique
        ? '编号缺失，count 和 nunique 都不增加。'
        : '缺失编号也是一行。size 增加 1，count 不变。'
      : duplicate && unique
        ? '同一线路已有此编号。count 增加 1，nunique 不变。'
        : '这一行计入两种统计，各增加 1。' + (unique ? '另一线路出现过的编号不影响本组。' : '')
    return {
      label: '第 ' + (i + 1) + ' 行',
      lines: [4, 5],
      values: [
        lines.map((l, j) => l + ' ' + a[j]).join(' · '),
        lines.map((l, j) => l + ' ' + b[j]).join(' · '),
      ],
      different: a.some((n, j) => n !== b[j]),
      groups: [a.slice(), b.slice()],
      note: row[0] + ' 线路，' + note,
    }
  })
  return {
    visual: { kind: 'group', lines, rows },
    code: [
      'import pandas as pd',
      'df = pd.DataFrame(' + pairs(rows) + ', columns=["line", "id"])',
      'g = df.groupby("line", sort=False)["id"]',
      'a = g.' + (unique ? 'count' : 'size') + '()',
      'b = g.' + (unique ? 'nunique' : 'count') + '()',
      'print(a.to_dict(), b.to_dict())',
    ],
    methods: unique ? ['甲 · count', '乙 · nunique'] : ['甲 · size', '乙 · count'],
    question: '从上到下逐行加入数据。哪一行首次让同一线路的两种统计不相等？',
    steps,
    followUp: '如果要报告真实的告警事件数，重复编号和缺失编号分别应当怎样核实？',
  }
}

const builders = { join, loop, alias, group }
export function trace(topic: TopicId, input: Input) {
  const modes = {
    join: ['dedup', 'all'],
    alias: ['ref', 'copy', 'deep'],
    loop: [''],
    group: ['unique', 'missing'],
  }
  if (!modes[topic].includes(input.mode)) throw Error('请选择当前主题支持的对照方式。')
  const result = builders[topic](input)
  return { ...result, first: result.steps.findIndex((s) => s.different) + 1 }
}
