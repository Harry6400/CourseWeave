import request from '../../src/api/request'
import { COURSE_NAME } from '../../src/teaching/course'
import { rehearsal } from './rehearsal'
import { emptyDraft, fresh, type Notebook } from '../../src/teaching/studio/lesson'
import type { LessonPreview } from '../../src/teaching/api/lessonLibrary'
import { example as lesson } from './graphExample'
import example from './courseSample.json'
import { sampleAdditions } from './sampleAdditions'
import { room, third, management, managementDetail } from './managementFixtures'
import { sampleOnly } from './localSample'
import type { GraphPreview } from '../../src/teaching/api/knowledge'
import type { NodeUsageResult } from '../../src/teaching/api/nodeUsage'

const task = '同一天的两条线路'
const initial: Notebook = {
  ...fresh(),
  draft: {
    ...emptyDraft(),
    title: task,
    knowledgeNodeIds: [7],
    goal: '构造重复键反例，说明只按日期连接为什么会引入错误。',
    graphVersion: 3,
  },
  rounds: [
    {
      topic: '多键连接',
      task,
      question: '行数相同，能证明配对正确吗？',
      total: 32,
      correct: 24,
      wrong: 4,
      unsure: 3,
      extra: 4,
      action: '换成门店数据独立验证',
      date: '2026-12-10 10:10',
    },
    {
      topic: '多键连接',
      task,
      question: '行数相同，能证明配对正确吗？',
      total: 32,
      correct: 12,
      wrong: 10,
      unsure: 6,
      extra: 13,
      action: '对照两组来源行',
      date: '2026-12-10 09:45',
    },
  ],
  timeline: [{ plan: 32, done: 30, total: 48, weeks: 5, action: '保留一次课内独立验证', date: '2026-12-10' }],
  observations: [
    {
      id: 'a1',
      alias: '样例甲',
      topic: '多键连接',
      task,
      help: 'AI 给出思路',
      facts: '指出日期错误，遗漏重复键用例。',
      levels: ['已展示', '已展示', '需练习', '待核实', '待核实'],
      date: '2026-12-10',
    },
    {
      id: 'a2',
      alias: '样例乙',
      topic: '多键连接',
      task,
      help: '尚未说明',
      facts: '能解释键并独立更换输入。',
      levels: ['已展示', '已展示', '已展示', '已展示', '已展示'],
      date: '2026-12-10',
    },
  ],
  practice: {
    teams: [],
    retests: [
      {
        source: 'a1',
        due: '2026-12-17',
        variant: '换成订单和门店',
        outcome: '独立需练习',
        evidence: '没有检查重复订单',
        date: '2026-12-17',
      },
      {
        source: 'a2',
        due: '2026-12-17',
        variant: '换成订单和门店',
        outcome: '独立通过',
        evidence: '用反例抓到多配',
        date: '2026-12-17',
      },
    ],
  },
}
const resource = {
  id: 11,
  resourceTitle: '行程与告警数据实训手册',
  classId: 91,
  resourceType: 'DOC',
  fileName: '行程示例.pdf',
  createdAt: '2026-12-02T12:00:00',
  knowledgeNodeIdsJson: '[7]',
}
const archived: LessonPreview = {
  summary: {
    id: 301,
    title: '两张表怎样配对',
    type: 'HOMEWORK',
    graphVersion: 3,
    topics: ['多键连接'],
    fileCount: 1,
    savedAt: '2026-10-09T12:10:00Z',
    edition: 1,
  },
  draft: {
    ...emptyDraft(),
    title: '两张表怎样配对',
    goal: '区分单键与多键的配对结果。',
    statement: '分别按日期、按线路和日期连接，逐一列出配对的行号。',
    probes: '为什么只核对总行数还不够？',
    knowledgeNodeIds: [7],
    resourceIds: [11],
    graphVersion: 3,
  },
  graphVersion: 3,
  revision: 1,
  topics: [{ id: 7, name: '多键连接', currentName: '多键连接' }],
  files: [{ id: 11, title: resource.resourceTitle, revision: 2, available: true, changed: false }],
}
const shelf = { items: [archived.summary], limit: 240, usedChars: 1300, maxChars: 4000000 }

export function searchDemo(ids: number[], nodeId = 7) {
  const direct = ids.includes(nodeId)
  const include = direct || (nodeId === 7 && ids.some((id) => id === 10 || id === 11))
  return {
    partial: false,
    modelReady: false,
    matches: include
      ? [
          {
            key: 'demo-quote',
            resourceId: 11,
            title: resource.resourceTitle,
            revision: 2,
            nodeId,
            topic: '多键连接',
            location: '第 4 页',
            second: null,
            quote: '先按线路和日期同时连接，再用告警编号检查重复与遗漏。',
            role: direct ? 'DIRECT' : 'PREREQUISITE',
            reason: direct ? '已确认关联目标知识点' : '已确认关联直接先修',
          },
        ]
      : [],
    uncovered: ids
      .filter((id) => id !== nodeId)
      .map((id) => example.nodes.find((n) => n.id === id)?.nodeName ?? '未覆盖'),
  }
}

function usage(
  nodeId: number,
  records: ReturnType<ReturnType<typeof rehearsal>['designs']>,
): NodeUsageResult {
  const value: NodeUsageResult = {
    courseId: 91,
    nodeId,
    graphVersion: 3,
    materials: [],
    designs: [],
    references: [],
    partial: false,
  }
  if (nodeId === 7) {
    value.materials.push({
      id: 11,
      title: '行程与告警数据实训手册',
      revision: 2,
      visibleTo: [
        { id: 91, name: room.className },
        { id: 92, name: third.className },
      ],
      confirmed: [{ location: '第 4 页', quote: '先按线路和日期同时连接，再用告警编号检查重复与遗漏。' }],
    })
  }
  value.designs = records.map((d) => ({
    ...d,
    className: d.classId === 91 ? room.className : third.className,
    archived: false,
    classOpen: true,
  }))
  return value
}

const deletedNode = {
  id: 125,
  kind: 'NODE',
  label: '连接基数',
  removedVersion: 3,
  removedAt: '2026-12-12T11:20:00Z',
  edgeCount: 1,
}
const deletedEdge = {
  id: 124,
  kind: 'EDGE',
  label: '多键连接 → 数据框',
  removedVersion: 2,
  removedAt: '2026-12-11T03:02:00Z',
  edgeCount: 1,
}
export function installFixtures(empty = false) {
  if (localStorage.getItem('token') || sessionStorage.getItem('token')) {
    document.querySelector('#app')!.textContent = '请在独立的本机开发端口打开此测试页。'
    throw Error('仅允许合成数据')
  }
  const compact =
    document.documentElement.dataset.sample === 'lesson' || new URLSearchParams(location.search).has('lesson')
  const courseMap = compact ? lesson : example
  const books = rehearsal(
    empty ? { ...courseMap, nodes: [], edges: [] } : courseMap,
    empty ? fresh() : initial,
  )
  const sample: Record<string, unknown> = {
    '/api/knowledge/v1/overview': {
      rooms: [room, third],
      studentCount: 60,
      confirmedCount: empty ? 0 : courseMap.nodes.length,
      graph: empty ? { ...courseMap, nodes: [], edges: [] } : courseMap,
      resourceCount: management.resources.length,
      recent: management.recent,
      linked: empty ? [] : management.linked,
      partial: false,
    },
    ...management.data,
    '/api/knowledge/courses': [{ ...room, courseName: COURSE_NAME, classes: [room, third] }],
    '/api/knowledge/graph': empty ? { ...courseMap, nodes: [], edges: [] } : courseMap,
    '/api/knowledge/v1/python-template': example,
    '/api/knowledge/v1/references': [],
    '/api/knowledge/v1/removals': {
      graphVersion: 3,
      items: empty ? [] : [deletedNode, deletedEdge],
      more: false,
    },
    '/api/knowledge/v1/removals/125': {
      graphVersion: 3,
      summary: deletedNode,
      problems: [],
      restorable: true,
      node: { id: 13, name: '连接基数', code: 'PY13', description: '通过来源行检查一对多连接和多对多连接。' },
      edges: [{ id: 18, source: '多键连接', target: '连接基数', relationType: 'PREREQUISITE' }],
    },
    '/api/knowledge/v1/removals/124': {
      graphVersion: 3,
      summary: deletedEdge,
      problems: [],
      restorable: false,
      edges: [
        {
          id: 17,
          source: '多键连接',
          target: '数据框',
          relationType: 'PREREQUISITE',
          problem: '先修或包含关系不能形成循环',
        },
      ],
    },
    '/api/classes/91/studio/v1/91/library': shelf,
    '/api/classes/91/studio/v1/91/library/301': archived,
    '/api/classes/91/studio/v1/92/library': { ...shelf, items: [], usedChars: 0 },
  }
  request.defaults.adapter = async (config) => {
    const studio = config.url?.match(/^\/api\/classes\/91\/studio\/v1\/(91|92)(\/evidence)?$/)
    if (studio) {
      const roomId = Number(studio[1])
      const reply = (data: unknown) => ({ data, headers: {}, status: 200, statusText: 'OK', config })
      if (!studio[2] && config.method === 'put') return reply(books.save(roomId, JSON.parse(config.data)))
      if (!studio[2] && config.method === 'get') return reply({ code: 200, data: books.read(roomId) })
      if (studio[2] && config.method === 'post') {
        const result = books.evidence(roomId, JSON.parse(config.data))
        return reply(
          result
            ? { code: 200, data: result }
            : { code: 409, message: '请核对本班任务标题、知识点和复测证据。' },
        )
      }
    }
    const match = config.url?.match(/nodes\/(\d+)\/usage/)
    const data =
      config.url === '/api/ai/knowledge-graph-draft/jobs'
        ? null
        : config.url === '/api/knowledge/v1/insights'
          ? books.insights(Number(config.params?.classId))
          : match
            ? usage(Number(match[1]), books.designs(Number(match[1])))
            : (sample[config.url!] ??
              managementDetail(config.url || '', config.params) ?? { total: 0, records: [] })
    const search =
      config.method === 'post' &&
      /^\/api\/classes\/91\/studio\/v1\/(91|92)\/evidence-search$/.test(config.url!)
    const local = config.method === 'post' && config.url === '/api/ai/knowledge-graph-draft/local'
    const preview =
      config.method === 'post' && config.url === '/api/knowledge/v1/python-template/preview-additions'
    const body = preview
      ? { code: 200, data: sampleAdditions(courseMap, example, JSON.parse(config.data).codes) }
      : local
        ? await sampleOnly(config.data, empty, courseMap)
        : search
          ? { code: 200, data: searchDemo(JSON.parse(config.data).knowledgeNodeIds) }
          : config.method === 'get'
            ? { code: 200, data: structuredClone(data) }
            : { code: 403, message: '合成数据演示仅供体验，未保存修改或发送文件。' }
    return { data: body, headers: {}, status: 200, statusText: 'OK', config }
  }
}

export const candidates: GraphPreview = {
  id: 'offline',
  graphVersion: 3,
  expiresAt: '',
  reused: ['A', 'B'],
  existingEdgeIndexes: [0],
  draft: {
    nodes: [
      {
        name: '数据框',
        code: 'A',
        description: '确定行的业务含义。',
        location: '第 2 页',
        quote: '行索引唯一并不保证业务主键唯一。',
        difficulty: '基础',
        level: 0,
      },
      {
        name: '多键连接',
        code: 'B',
        description: '按线路和日期连接。',
        location: '第 4 页',
        quote: '同时使用线路与日期两个字段匹配行程和告警。',
        difficulty: '进阶',
        level: 0,
      },
      {
        name: '连接基数',
        code: 'C',
        description: '辨别一对多连接和多对多连接。',
        location: '第 5 页',
        quote: '右表存在重复键时，应在连接前确认预期的匹配数量。',
        difficulty: '进阶',
        level: 0,
      },
      {
        name: '一对多校验',
        code: 'D',
        parentCode: 'C',
        description: '用约束验证左表键的唯一性。',
        location: '第 6 页',
        quote: '如果左表一行行程对应右表多条告警，可检查 one_to_many 约束。',
        difficulty: '综合',
        level: 1,
      },
    ],
    edges: [
      { sourceCode: 'A', targetCode: 'B', relationType: 'PREREQUISITE' },
      { sourceCode: 'B', targetCode: 'C', relationType: 'PREREQUISITE' },
      { sourceCode: 'C', targetCode: 'D', relationType: 'CONTAINS' },
    ],
  },
}
