import { sample } from '../../src/teaching/components/graphMaterialExample'
import type { GraphPreview } from '../../src/teaching/api/knowledge'
import { example as lesson } from './graphExample'

// TeachingStudioHttpTest -Dteaching.sample=true, seven-line synthetic example.
// One fixture per source line or link. Source selection is checked before replaying the result.
const evidence: GraphPreview['draft']['nodes'] = [
  {
    name: '模块导入',
    code: 'LOCAL-MODULE',
    description: '区分包名、别名与本地变量，解释名称来自哪个模块。',
    difficulty: '基础',
    level: 0,
    location: '脚本 · 第1行',
    quote: 'import pandas as pd',
  },
  {
    name: '文件读取',
    code: 'LOCAL-FILE',
    description: '核对分隔符、编码和字段类型，比较预期与实际读取的列。',
    difficulty: '基础',
    level: 0,
    location: '脚本 · 第2行',
    quote: "trips = pd.read_csv('trips.csv')",
  },
  {
    name: '缺失值',
    code: 'LOCAL-MISSING',
    description: '对比保留、填充和丢弃空值对统计结果的影响。',
    difficulty: '进阶',
    level: 0,
    location: '脚本 · 第4行',
    quote: "valid = alerts.dropna(subset=['line', 'day'])",
  },
  {
    name: '多键连接',
    code: 'LOCAL-MULTI',
    description: '只改变一个匹配字段，用两组数据检验行数相同是否仍会错配。',
    difficulty: '进阶',
    level: 0,
    location: '脚本 · 第5行',
    quote: "paired = trips.merge(valid, on=['line', 'day'])",
  },
  {
    name: '分组聚合',
    code: 'LOCAL-GROUP',
    description: '核对每组记录数、非空计数和唯一值个数的差异。',
    difficulty: '进阶',
    level: 0,
    location: '脚本 · 第6行',
    quote: "counts = paired.groupby('line').size()",
  },
  {
    name: '结果校验',
    code: 'LOCAL-TEST',
    description: '用边界输入和反例检验断言是否能发现错误。',
    difficulty: '综合',
    level: 0,
    location: '脚本 · 第7行',
    quote: 'assert counts.sum() == len(paired)',
  },
]
const links: NonNullable<GraphPreview['localReview']>['links'] = [
  {
    sourceCode: 'LOCAL-FILE',
    targetCode: 'LOCAL-MISSING',
    kind: 'FLOW',
    reason: '脚本 · 第3行 定义 alerts，脚本 · 第4行 使用同名变量',
  },
  {
    sourceCode: 'LOCAL-FILE',
    targetCode: 'LOCAL-MULTI',
    kind: 'FLOW',
    reason: '脚本 · 第2行 定义 trips，脚本 · 第5行 使用同名变量',
  },
  {
    sourceCode: 'LOCAL-MISSING',
    targetCode: 'LOCAL-MULTI',
    kind: 'FLOW',
    reason: '脚本 · 第4行 定义 valid，脚本 · 第5行 使用同名变量',
  },
  {
    sourceCode: 'LOCAL-MULTI',
    targetCode: 'LOCAL-GROUP',
    kind: 'FLOW',
    reason: '脚本 · 第5行 定义 paired，脚本 · 第6行 使用同名变量',
  },
  {
    sourceCode: 'LOCAL-GROUP',
    targetCode: 'LOCAL-TEST',
    kind: 'FLOW',
    reason: '脚本 · 第6行 定义 counts，脚本 · 第7行 使用同名变量',
  },
  {
    sourceCode: 'LOCAL-MULTI',
    targetCode: 'LOCAL-TEST',
    kind: 'FLOW',
    reason: '脚本 · 第5行 定义 paired，脚本 · 第7行 使用同名变量',
  },
  {
    sourceCode: 'LOCAL-FILE',
    targetCode: 'LOCAL-MISSING',
    kind: 'SEQUENCE',
    reason: '按 Python 课程常见讲解顺序建议，请按本班情况确认',
  },
  {
    sourceCode: 'LOCAL-MULTI',
    targetCode: 'LOCAL-TEST',
    kind: 'SEQUENCE',
    reason: '按 Python 课程常见讲解顺序建议，请按本班情况确认',
  },
]
const edges: GraphPreview['draft']['edges'] = links.map(({ sourceCode, targetCode, kind }) => ({
  sourceCode,
  targetCode,
  relationType: kind === 'FLOW' ? 'RELATED' : 'PREREQUISITE',
}))

export function localSample(empty = false, example = lesson): GraphPreview {
  const ids = new Map(evidence.map((n) => [n.code, example.nodes.find((p) => p.nodeName === n.name)?.id]))
  return {
    id: 'offline-local',
    graphVersion: example.graphVersion,
    expiresAt: '',
    draft: { nodes: evidence, edges },
    reused: empty ? [] : evidence.filter((n) => ids.get(n.code) != null).map((n) => n.code),
    existingEdgeIndexes: empty
      ? []
      : edges.flatMap((edge, i) =>
          example.edges.some(
            (e) =>
              e.relationType === edge.relationType &&
              e.sourceNodeId === ids.get(edge.sourceCode) &&
              e.targetNodeId === ids.get(edge.targetCode),
          )
            ? [i]
            : [],
        ),
    localReview: {
      units: 7,
      matchedUnits: 7,
      excluded: 0,
      links,
      matches: evidence.map(({ code }) => ({
        code,
        kind: 'OPERATION',
        occurrences: code === 'LOCAL-FILE' ? 2 : 1,
      })),
    },
  }
}

export async function sampleOnly(payload: unknown, empty = false, example = lesson) {
  const file = payload instanceof FormData ? payload.get('file') : null
  if (
    file instanceof File &&
    file.name === '粘贴内容.py' &&
    file.size === sample.length &&
    (await file.text()) === sample
  )
    return { code: 200, data: localSample(empty, example) }
  return {
    code: 403,
    message: '离线版只回放内置双表案例。请选择「粘贴内容 → 试用双表案例」，或在教学版使用自己的材料。',
  }
}
