export type TaskStatus = 'draft' | 'published' | 'ending' | 'grading' | 'reviewed' | 'closed' | 'ended'

interface Progress {
  type: string
  completed: number
  total: number
  pendingReview: number
  statsUnavailable?: boolean
}

// 缺交也可能已有教师录入的分数，只有真实提交才计入完成数。
export function hasSubmission(row: { status: string; submitAt?: string | null }) {
  return Boolean(row.submitAt) && row.status !== 'MISSING' && row.status !== 'NOT_SUBMITTED'
}

// 未提交的学生单独计入缺交处理，不作为待批改的答卷。
export function taskStatus(status: string, startAt?: string | null, deadlineAt?: string | null, progress?: Progress): TaskStatus {
  if (status === 'GRADED') return 'ended'
  if (status === 'READY_TO_PUBLISH') return 'reviewed'
  const now = Date.now()
  if (status === 'DRAFT' || (startAt && Date.parse(startAt.replace(' ', 'T')) > now)) return 'draft'
  const closed = !!deadlineAt && Date.parse(deadlineAt.replace(' ', 'T')) <= now
  // 与工作台一致，阅读、签到和视频按完成情况核对，无需逐份批改。
  if (progress && ['reading', 'checkin', 'video'].includes(progress.type)) {
    if (!progress.statsUnavailable && progress.completed > 0 &&
        (closed || (progress.total > 0 && progress.completed >= progress.total))) return 'reviewed'
    if (closed) return 'closed'
  }
  if (progress && !progress.statsUnavailable && ['homework','exam'].includes(progress.type)) {
    if (progress.pendingReview > 0 && (closed || progress.type === 'exam')) return 'grading'
    if (!progress.pendingReview && (closed || (progress.total > 0 && progress.completed >= progress.total))) return 'reviewed'
  }
  if (closed) return 'grading'
  return deadlineAt && Date.parse(deadlineAt.replace(' ', 'T')) - now <= 86400000 ? 'ending' : 'published'
}
