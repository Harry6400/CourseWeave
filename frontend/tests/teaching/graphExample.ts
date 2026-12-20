import type { KnowledgeGraphData } from '../../src/teaching/api/knowledge'
const labels = [
  '变量与类型',
  '列表与字典',
  '文件读取',
  '数据框',
  '条件筛选',
  '缺失值',
  '多键连接',
  '数据去重',
  '分组聚合',
  '结果校验',
  '告警分析',
  '数据可视化',
]
const links = [
  [1, 3],
  [1, 4],
  [2, 4],
  [2, 5],
  [3, 6],
  [3, 7],
  [4, 7],
  [4, 8],
  [5, 9],
  [6, 10],
  [7, 10],
  [7, 11],
  [9, 12],
  [8, 7],
  [11, 8],
  [9, 11],
]
export const example: KnowledgeGraphData = {
  courseId: 91,
  graphVersion: 3,
  nodes: labels.map((nodeName, i) => ({
    nodeName,
    id: i + 1,
    courseId: 91,
    catalogNodeId: i < 2 ? 1 : 2,
    nodeCode: 'PY' + String(i + 1).padStart(2, '0'),
    difficulty: i < 2 ? '入门' : i < 5 ? '基础' : i < 9 ? '进阶' : '综合',
    sourceType: 'TEMPLATE',
    level: 0,
    status: 'CONFIRMED',
    description:
      i === 6
        ? '同时按线路和日期连接行程与告警。即使输出行数一致，也要用来源行编号排查错配和遗漏。'
        : '用最小数据说明「' + nodeName + '」的作用，并用边界条件验证。',
  })),
  edges: links.map(([sourceNodeId, targetNodeId], i) => ({
    id: i + 1,
    sourceNodeId,
    targetNodeId,
    relationType: i === 14 ? 'EXPLAINS' : i >= 13 ? 'RELATED' : 'PREREQUISITE',
    weight: 1,
  })),
}
