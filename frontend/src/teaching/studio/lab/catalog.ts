export interface Input {
  first: string
  second: string
  mode: string
}

interface Example extends Input {
  title: string
}

interface Topic {
  title: string
  question: string
  first: string
  second: string
  hint: string
  options: [string, string][]
  presets: Example[]
}

export const topics = {
  join: {
    title: '多键连接',
    question: '行数一样，配对就正确吗？',
    first: '行程表 · 线路和日期',
    second: '告警表 · 线路和日期',
    hint: 'A1 表示 A 线路第 1 天。线路 A–C，日期 1–9，逗号分隔。左表最多 3 行，右表最多 4 行。',
    options: [
      ['dedup', '甲先按双键去重'],
      ['all', '甲保留所有告警'],
    ],
    presets: [
      { title: '同日两条线路', first: 'A1, B2', second: 'A1, A1, B1, B2', mode: 'dedup' },
      { title: '同站多条告警', first: 'A1, A1', second: 'A1, A1, B2', mode: 'all' },
      { title: '不同日期', first: 'B1, A2', second: 'B2, C3, A2', mode: 'all' },
    ],
  },
  loop: {
    title: '循环累加',
    question: '输出相同，中间步骤会不同吗？',
    first: '每次增减的数量',
    second: '',
    hint: '填 1–6 个整数，范围 −99 至 99，用逗号分隔。可以尝试负数或零。',
    options: [],
    presets: [
      { title: '进货与退货', first: '2, -2, 5', second: '', mode: '' },
      { title: '从零开始', first: '0, 0, 5, 1', second: '', mode: '' },
      { title: '只有一笔', first: '-3', second: '', mode: '' },
    ],
  },
  alias: {
    title: '列表拷贝',
    question: '改动 x，为什么 y 也跟着变？',
    first: '两个内层列表的初值',
    second: '追加值、替换值',
    hint: '每栏填两个整数，范围 −99 至 99，用逗号分隔。先向第一个列表追加，再替换第二个列表。',
    options: [
      ['ref', '直接赋值'],
      ['copy', '浅拷贝'],
      ['deep', '深拷贝'],
    ],
    presets: [
      { title: '复制外层', first: '1, 2', second: '3, 8', mode: 'copy' },
      { title: '两个名字', first: '3, 4', second: '1, 7', mode: 'ref' },
      { title: '分别独立', first: '5, 2', second: '6, 0', mode: 'deep' },
    ],
  },
  group: {
    title: '分组计数',
    question: '重复编号与空值各算几次？',
    first: '每条记录的线路和告警编号',
    second: '',
    hint: 'A1 表示 A 线路的 1 号告警，A- 表示编号缺失。线路 A–C，编号 1–9，最多 6 条，用逗号分隔。',
    options: [
      ['unique', 'count 与 nunique'],
      ['missing', 'size 与 count'],
    ],
    presets: [
      { title: '不同线路同编号', first: 'A1, B1, A1, B-, A2', second: '', mode: 'unique' },
      { title: '缺少编号', first: 'A1, A-, A2, B-', second: '', mode: 'missing' },
      { title: '全部缺失', first: 'A-, B-, A-', second: '', mode: 'unique' },
    ],
  },
} satisfies Record<string, Topic>

export type TopicId = keyof typeof topics

export function defaults(topic: TopicId): Input {
  const { first, second, mode } = topics[topic].presets[0]
  return { first, second, mode }
}
