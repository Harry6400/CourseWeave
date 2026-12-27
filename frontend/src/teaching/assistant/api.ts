import request from '../../api/request'

export const kinds = { COURSE: '建课材料', PAPER: '组卷', TASK: '任务设计', MEMO: '教学偏好' }
export const tasks = { HOMEWORK: '作业', READING: '阅读', VIDEO: '视频', EXAM: '考试', CHECKIN: '签到' }
export const states = { PENDING: '待审阅', APPROVED: '已采用', ARCHIVED: '已归档' }
export const questionTypes = { SINGLE: '单选', MULTIPLE: '多选', FILL: '填空', SHORT: '简答', CODING: '编程' }
export const roles = {
  SYLLABUS: '本期大纲', LESSON: '讲解', EXERCISE: '验证活动', CODE: '代码', EXAMPLE: '实例',
  HISTORY: '历史参考', DEFERRED: '暂缓',
}
export const stages = { OBSERVED: '初次作答', GUIDED: '提示之后', INDEPENDENT: '独立复测' }
export type Kind = keyof typeof kinds
export type Action = 'APPROVE' | 'ARCHIVE' | 'REOPEN' | 'FORGET' | 'SAVE'
export type Source = { source: string; location: string; role: keyof typeof roles; text: string; fingerprint: string }
export type Question = {
  type: keyof typeof questionTypes
  stem: string
  options: string[]
  answer: string
  analysis: string
  points: number
  knowledgeNodeIds: number[]
  source: string
  selected: boolean
  reviewNote: string
  estimatedMinutes?: number
}
export type Proposal = {
  kind: Kind
  title: string
  classId: number
  graphVersion: number
  description: string
  taskType?: keyof typeof tasks
  knowledgeNodeIds: number[]
  questions: Question[]
  sources: Source[]
  aiPolicy: string
  probe: string
  minutes?: number
  expiresOn: string
  share: boolean
}
export type Header = Pick<Proposal, 'title' | 'kind' | 'classId' | 'graphVersion'> & {
  id: number
  courseId: number
  state: keyof typeof states
  revision: number
  referenceId?: number
  origin: 'WEB' | 'ASSISTANT'
  changedAt: string
}
export type History = { revision: number; action: Action | 'CREATE'; reason: string; at: string }
export type Detail = {
  header: Header; proposal: Proposal; history: History[]
  referencedNodes?: { id: number; nodeName: string }[]
}
export type Grant = { id: number; label: string; drafts: boolean; expiresAt: string; revokedAt?: string }
export type Receipt = { id: number; state: string; revision: number; replayed: boolean }
export type Outcome = {
  courseId: number; classId: number; graphVersion: number; draftRevision: number; referenceId: number
  externalTaskId: string; taskVersion: string; roundId: string; stage: keyof typeof stages; knowledgeNodeId: number
  enrolled: number; responded: number; assessed: number; correct: number
  missedUnmatched: number; missedRepeat: number; action: string
}
export type Observation = { id: number; outcome: Outcome; receivedAt: string; unanswered: number; undecided: number; other: number; suggestion: string }
export type Packet = {
  schema: string; published: false; courseId: number; classId: number; draftId: number; revision: number
  referenceId?: number
  graphVersion: number; knowledgeNodeIds: number[]; title: string; aiPolicy: string
  taskType: keyof typeof tasks; independentCheck?: string; learningGoals?: string[]; questions?: Question[]
}

const base = '/api/knowledge/v1/assistant'

export function assistant(courseId: number) {
  const params = { courseId }
  const call = async <T>(method: string, path: string, body?: unknown, query?: object) => {
    const { data } = await request.request<unknown, { data: T }>({
      url: base + path, params: { ...params, ...query }, method, data: body, skipGlobalErrorMessage: true,
    })
    if (data == null) throw Error('没有收到有效回执，请刷新核对。')
    return data
  }
  const at = (id: number) => '/drafts/' + id
  return {
    grants: () => call<Grant[]>('GET', '/grants'),
    issue: (body: { label: string; drafts: boolean; hours: number }) =>
      call<{ grant: Grant; token: string }>('POST', '/grants', body),
    revoke: (id: number) => call<Grant>('DELETE', '/grants/' + id),
    list: (before?: number) => call<Header[]>('GET', '/drafts', undefined, { before }),
    create: (proposal: Proposal, requestId: string) => call<Receipt>('POST', '/drafts', { proposal, requestId }),
    detail: (id: number) => call<Detail>('GET', at(id)),
    approved: (id: number, revision: number) =>
      call<{ revision: number; proposal: Proposal }>('GET', at(id) + '/approved/' + revision),
    review: (id: number, revision: number, action: Action, proposal?: Proposal, reason?: string) =>
      call<Header>('PUT', at(id), { revision, action, proposal, reason }),
    packet: (id: number, revision: number, brief: boolean) =>
      call<Packet>('GET', at(id) + '/handoff', undefined, { revision, brief }),
    observations: (id: number) => call<Observation[]>('GET', at(id) + '/observations'),
    observe: (id: number, body: Outcome) => call<Observation>('POST', at(id) + '/observations', body),
  }
}

export function problem(cause: unknown) {
  return cause instanceof Error && !('request' in cause)
    ? cause.message : '连接中断，暂时无法确认结果。请核对服务和记录，保留当前内容。'
}
export function moment(date: string) {
  return new Date(date).toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false })
}
export function download(name: string, data: unknown) {
  const blob = data instanceof Blob ? data : new Blob([JSON.stringify(data, null, 2) + '\n'], { type: 'application/json' })
  const link = document.createElement('a')
  link.download = name.replace(/[/\\:*?"<>|]/g, '-')
  link.href = URL.createObjectURL(blob)
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 30000)
}
