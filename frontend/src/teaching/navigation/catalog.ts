import type { TeachingOverview } from '../api/overview'

export const groups = ['开课与班级', '备课与选材', '课堂教学', '课后跟进'] as const
type Stage = (typeof groups)[number]
export type Destination = { path: string; query?: Record<string, string | number> }
export type Entry = {
  id: string
  name: string
  place: string
  terms: string
  group?: Stage
  to: Destination
}

export type Scope = {
  courseId?: number
  classId?: number
  ordinary?: boolean
  catalogNodeId?: number
  overview?: TeachingOverview
  stale?: boolean
  // The workbench must not silently substitute another class after an invalid deep link.
  requireClass?: boolean
}

export function directory(scope: Scope): Entry[] {
  const { courseId, classId } = scope
  const room: Record<string, number> = classId ? { classId } : {}
  const chapter: Record<string, number> = scope.catalogNodeId && courseId ? { catalogNodeId: scope.catalogNodeId } : {}
  const rows: Entry[] = []
  function add(stage: number, id: string, name: string, place: string, terms: string,
    page: string, query?: Destination['query']) {
    rows.push({ id, name, place, terms, group: groups[stage], to: { path: '/teacher/' + page, query } })
  }
  const inClass = !!classId || !scope.requireClass
  add(0, 'course', '开课核对', '课程管理', '建课 开设课程 编辑课程 课程信息 教材 学分 课程档案 kckd kcgl kecheng', 'courses')
  add(0, 'rooms', '管理教学班', '班级管理', '创建班级 新建班级 批量导入班级 复制邀请码 bjgl banji', 'classes')
  add(0, 'compare', '跨班人数核对', '班级管理', '合班 跨班人数核对 班级对比 共同成员 学生去重', 'classes', { tool: 'compare' })
  add(0, 'students', '学生名单', '学生管理', '添加学生 花名册 导出学生 学号 学生名册 学生库 xsgl xsmd xuesheng', 'students', room)
  if (inClass) {
    add(0, 'roster', '导入学生名单', '学生管理', '批量导入 加学生 上传名单 导入花名册 导入名单 学生导入 名单导入 批量添加学生 导入学号 CSV drxs drmd', 'students', { ...room, action: 'import' })
    add(0, 'check', '核对外部名单', '学生管理', '对比学生名单 匹配学号 重复学号 点名册 核对花名册', 'students', { ...room, tool: 'check' })
  }
  if (courseId) {
    add(0, 'catalog', '编排课程目录', '课程管理', '大纲 导入大纲 章节 课程目录 教学目录 发布目录 课程大纲 kcml', 'courses/' + courseId + '/catalog')
    add(0, 'invite', '邀请与分班', '课程管理', '邀请学生 邀请码 分班 班级成员', 'courses/' + courseId + '/classes')
  }
  add(1, 'coverage', '班级对照', '教学资源', '各班章节资料 覆盖 对照表 跨班复用 bjdz', 'compare',
    courseId ? { courseId, ...room, ...chapter } : undefined)
  add(1, 'resources', '找教学资源', '教学资源', '课件 讲义 课堂资料 资源库 下载资料 搜资料 换版 资料管理 jxzy ziyuan', 'resources', room)
  add(1, 'graph', '知识图谱', '知识图谱', '关系网 先修关系 节点 知识点 图谱编辑 知识地图 zstp zhishitupu', 'knowledge-graph', room)
  add(1, 'assistant', '备课审阅', '备课审阅', '教师助手 审批 审阅草稿 题源整理 组卷 题目去重 交接 连接助手 CLI MCP Agent bk sy', 'assistant',
    courseId ? { courseId, ...room } : undefined)
  if (inClass) {
    add(1, 'planner', '规划课时', '路径规划', '排课 排一节课 安排一堂课 教学路径 学习路径 课时安排 时间分配 45分钟 先修链 ljgh paike', 'planner', room)
    add(1, 'design', '设计教学任务', '教学设计', '备课 写教案 任务设计 设计作业 学习目标 草稿 教案设计 jxsj beike', 'studio', room)
    add(1, 'upload', '上传资料', '教学资源', '上传课件 导入课件 上传资源 上传文件 PPT PDF 教材 视频 添加资料 sczl shangchuan', 'resources', { ...room, action: 'upload' })
    add(1, 'match', '按知识点选材', '教学资源', '资料缺口 补资料 按单元找资料 配套选材 资料关联', 'resources', { ...room, tool: 'match' })
    add(1, 'batch', '批量上传资料', '教学资源', '批量导入资料 多文件 批量上传课件', 'resources', { ...room, tool: 'batch' })
    add(1, 'library', '本班教案库', '教学设计', '历史教案 复用教案 收藏 旧教案 保存版本 jak', 'studio', { ...room, panel: 'library' })
    add(1, 'inspect', '材料预检', '教学设计', '检查资料 csv 讲稿检查 课前检查', 'studio', { ...room, tool: 'inspect' })
    add(2, 'ask', '问课程', '问课程', '提问 问答 查先修 问知识点 查出处 讲解 Python wkc wenkecheng', 'ask', room)
    add(2, 'walk', '课堂路线预演', '教学设计', '模拟上课 课堂预演 两种讲法 预测输出 课堂演练 山水路径', 'studio', { ...room, tool: 'walk' })
    add(2, 'tutor', '数字助教试讲', '教学设计', '试讲 数字人 代码讲稿 语音演示 讲课 AI助教 演示代码 sz zj shijiang', 'studio', { ...room, tool: 'tutor' })
    add(2, 'example', 'Python 随堂例题', '问课程', '找例题 Python练习 代码预测 习题 示例 例子 py python', 'ask', { ...room, tool: 'example' })
    add(2, 'observe', '登记课堂观察', '教学设计', '课堂与学情 课堂记录 学习证据 观察记录 学情登记', 'studio', { ...room, tool: 'observe' })
    add(3, 'radar', '查看教学雷达', '教学雷达', '薄弱点 待复测 学情分析 教学覆盖 单元覆盖 复练 班级对比 jxld leida', 'radar', room)
    add(3, 'evidence', '查看证据汇总', '教学设计', '复测结果 复测反馈 学情证据 复练 跟进 证据汇总', 'studio', { ...room, panel: 'evidence' })
    add(3, 'retests', '一周复测', '教学设计', '复测 独立复测 复习 一周后检测', 'studio', { ...room, tool: 'retests' })
    add(3, 'errors', '错因分组', '教学设计', '错误分析 归因 错题分类 常见错误', 'studio', { ...room, tool: 'errors' })
    add(3, 'feedback', '分层反馈', '教学设计', '因材施教 个性化反馈 分层教学', 'studio', { ...room, tool: 'feedback' })
    add(2, 'peers', '同伴编程', '教学设计', '同桌 结对编程 两人练习', 'studio', { ...room, tool: 'peers' })
    add(2, 'prediction', '预测与进度', '教学设计', '预测进度 课堂进度 随堂预测', 'studio', { ...room, tool: 'prediction' })
    add(0, 'preferences', '本班教学偏好', '教学设计', '偏好 教学偏好 教学设置', 'studio', { ...room, tool: 'preferences' })
    add(3, 'research', '教研复盘', '教学设计', '教学反思 教学效果 教研分析 课后复盘 fupan', 'studio', { ...room, tool: 'research' })
    add(3, 'updates', '自学与课程更新', '教学设计', '学生自学 教学更新 资料更新 调研 问卷', 'studio', { ...room, tool: 'updates' })
  }
  add(1, 'extract', '从材料构图', '知识图谱', 'AI提取 知识抽取 生成知识图谱 从材料增补 导入图谱 从课件生成图谱', 'knowledge-graph', { ...room, tool: 'extract' })
  add(1, 'references', '知识点引用', '知识图谱', '知识点使用情况 引用来源 引文出处', 'knowledge-graph', { ...room, tool: 'references' })
  add(1, 'recovery', '最近删除的知识点', '知识图谱', '回收站 恢复知识点 误删 找回 删除记录', 'knowledge-graph', { ...room, tool: 'recovery' })
  for (const item of rows) {
    if (courseId && item.id === 'course') item.to.query = { courseId, ...room }
    if (item.id === 'catalog' && (classId || scope.catalogNodeId)) item.to.query = { ...room, ...chapter }
  }
  // Course-specific tools such as the Python lesson planner reject a class from another course.
  if (scope.ordinary && courseId) {
    return rows.filter(item => !['/teacher/studio', '/teacher/ask', '/teacher/planner', '/teacher/radar'].includes(item.to.path)
      && !['references', 'recovery', 'extract'].includes(item.id)).map(item => {
      if (item.to.path === '/teacher/resources') item.to.query = { ...item.to.query, courseId }
      if (item.to.path === '/teacher/knowledge-graph') item.to.query = classId ? { courseId, lessonClass: classId } : { courseId }
      return item
    })
  }
  return rows
}

export function courseItems({ overview, classId, courseId, stale }: Scope): Entry[] {
  if (!overview || !courseId || stale || overview.rooms[0]?.id !== courseId) return []
  const items: Entry[] = []
  const graph = overview.graph
  if (graph && graph.courseId === courseId && graph.nodes.length === overview.confirmedCount &&
      graph.nodes.length <= 4000 && Number.isSafeInteger(graph.graphVersion)) {
    for (const n of graph.nodes) {
      if (n.status !== 'CONFIRMED' || n.courseId !== courseId) continue
      items.push({
        id: 'node-' + n.id, name: n.nodeName, place: '知识图谱 · ' + (n.nodeCode || '#' + n.id),
        terms: n.nodeCode ?? '', to: { path: '/teacher/knowledge-graph',
          query: { courseId, nodeId: n.id, v: graph.graphVersion, ...(classId ? { classId } : {}) } },
      })
    }
  }
  for (const r of overview.recent ?? []) {
    if (!Number.isSafeInteger(r.id) || !(r.resourceTitle || r.fileName)) continue
    items.push({ id: 'file-' + r.id, name: r.resourceTitle || r.fileName, place: '教学资源 · 最近上传',
      terms: r.fileName ?? '', to: { path: '/teacher/resources', query: { resourceId: r.id } } })
  }
  return items
}

export function nextTask(scope: Scope) {
  const data = scope.overview
  const room = data?.rooms.find(r => r.id === scope.classId && r.status === 'OPEN')
  if (!data || scope.stale || !room || data.rooms[0]?.id !== scope.courseId) return
  if (data.confirmedCount === 0) return { id: 'extract', why: '课程还没有已确认的知识点' }
  if (data.resourceCount === 0) return { id: 'upload', why: '课程还没有教学资料' }
  if (room.studentCount === 0) return { id: 'roster', why: '当前班级还没有学生' }
  if (!data.partial && data.graph?.nodes.length === data.confirmedCount && data.confirmedCount &&
      data.linked.length < data.confirmedCount) return { id: 'match', why: '仍有知识点未关联资料' }
  if (data.confirmedCount) return { id: 'planner', why: '可用已确认的先修关系安排课时' }
}
