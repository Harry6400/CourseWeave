import { onBeforeUnmount, ref, shallowRef } from 'vue'
import { graphJobs, type GraphJob } from '../api/graphJobs'
import type { GraphPreview } from '../api/knowledge'

/** Only status reads are repeated. Starting, cancelling and confirming always require a user action. */
export function useGraphJob(course: () => number, show: (preview: GraphPreview) => void) {
  const job = shallowRef<GraphJob>()
  const issue = ref('')
  const pending = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined
  let active: AbortController | undefined

  function stop() {
    active?.abort()
    active = undefined
    clearTimeout(timer)
    pending.value = false
  }

  function reset() {
    stop()
    issue.value = ''
    job.value = undefined
  }

  function display(value: GraphJob | null) {
    if (!value || value.phase === 'CANCELLED') {
      job.value = undefined
      return
    }
    if (
      !value.id ||
      !['READY', 'RUNNING', 'COMPLETE', 'FAILED'].includes(value.phase) ||
      !Number.isSafeInteger(value.characters) ||
      value.characters < 1 ||
      !Number.isSafeInteger(value.graphVersion) ||
      value.graphVersion < 0 ||
      !Number.isInteger(value.total) ||
      value.total < 1 ||
      value.total > 16 ||
      !Number.isInteger(value.completed) ||
      value.completed < 0 ||
      value.completed > value.total
    )
      throw Error('无法核对任务状态，请重新查看进度。')
    if (value.phase === 'COMPLETE') {
      if (
        !value.preview ||
        value.graphVersion !== value.preview.graphVersion ||
        value.completed !== value.total
      )
        throw Error('预览与图谱版本不符，请重试。')
      show(value.preview)
    }
    job.value = value
    if (value.phase === 'RUNNING') timer = setTimeout(() => void run('poll'), 1500)
  }

  async function run(
    action: 'current' | 'prepare' | 'start' | 'poll' | 'cancel',
    file?: File,
    guidance?: string,
  ) {
    if (pending.value) return
    const existing = job.value
    if (action === 'prepare' && !file) return
    if (action === 'start' && existing?.phase !== 'READY') return
    if (['poll', 'cancel'].includes(action) && !existing) return
    stop()
    const id = course()
    const requests = graphJobs(id)
    active = new AbortController()
    const signal = active.signal
    issue.value = ''
    pending.value = action !== 'poll'
    try {
      const response = await (action === 'current'
        ? requests.current(signal)
        : action === 'prepare'
          ? requests.prepare(file!, guidance)
          : action === 'start'
            ? requests.start(existing!.id, existing!.total)
            : action === 'cancel'
              ? requests.cancel(existing!.id)
              : requests.get(existing!.id, signal))
      if (signal.aborted || course() !== id) return
      if (!response.data && action !== 'current') throw Error('没有收到任务状态，请重新查看进度。')
      if (action === 'prepare' && response.data?.phase !== 'READY') throw Error('预检状态有误，请重新核对。')
      if (existing && action !== 'current' && action !== 'prepare' && response.data?.id !== existing.id)
        throw Error('构图任务已变更，请重新查看进度。')
      display(response.data)
    } catch (e) {
      if (signal.aborted || course() !== id) return
      const problem = (e as { response?: { data?: { message?: string } } })?.response?.data?.message
      if (action === 'poll' || action === 'start' || action === 'cancel') {
        issue.value = '暂时无法确认构图状态。请先刷新进度，系统不会自动重新发送材料。'
      } else issue.value = problem || (e instanceof Error ? e.message : '无法读取构图状态，请稍后重试。')
    } finally {
      if (!signal.aborted) pending.value = false
    }
  }

  onBeforeUnmount(stop)
  return { job, issue, pending, reset, run }
}
