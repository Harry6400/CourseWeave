import { onBeforeUnmount, ref, watch, type Ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { studio } from '../../api/studio'
import type { Draft } from '../lesson'

interface Scope {
  api: ReturnType<typeof studio>
  revision: number
  version: number
  memory: string
}

/** One optional draft at a time. Local choices supersede pending remote work immediately. */
export function usePromptCandidate(props: Scope, draft: Ref<Draft>, topic: Readonly<Ref<string>>) {
  const includeMemory = ref(false)
  const candidate = ref('')
  const pending = ref(false)
  const warning = ref('')
  let controller: AbortController | undefined
  let fromModel = false
  function cancel() {
    controller?.abort()
    controller = undefined
    pending.value = false
    warning.value = ''
  }
  function choose(text: string) {
    cancel()
    fromModel = false
    candidate.value = text
  }
  watch([draft, topic, () => props.api, () => props.version, () => draft.value.goal,
    () => draft.value.graphVersion, () => draft.value.knowledgeNodeIds.join(',')],
    () => choose(''), { flush: 'sync' })
  watch([includeMemory, () => props.memory, () => props.revision], () => {
    if (fromModel) choose('')
    else cancel()
  }, { flush: 'sync' })
  watch([() => props.api, () => props.memory], () => { includeMemory.value = false }, { flush: 'sync' })
  onBeforeUnmount(cancel)

  async function ask() {
    if (pending.value) return
    const input = {
      topic: topic.value, goal: draft.value.goal, includeMemory: includeMemory.value && !!props.memory,
      revision: props.revision, graphVersion: props.version,
    }
    if (!input.topic || !input.goal.trim()) return ElMessage.warning('请先选择知识点并填写目标')
    if (input.graphVersion !== draft.value.graphVersion) return ElMessage.warning('请先核对当前图谱版本')
    if (input.topic.length + input.goal.length > 2000) return ElMessage.warning('知识点和教学目标合计请控制在 2,000 字内')
    controller = new AbortController()
    const { signal } = controller
    pending.value = true
    warning.value = ''
    const preview = ['知识点　' + input.topic, '目标　' + input.goal,
      input.includeMemory ? '教学偏好　' + props.memory : '不带偏好'].join('\n')
    try {
      const confirmed = await ElMessageBox.confirm(preview, '确认发给模型的内容，发送可能产生费用', {
        autofocus: false, confirmButtonText: '发送', cancelButtonText: '取消',
      }).then(() => true, () => false)
      if (signal.aborted || !confirmed) return
      const { data } = await props.api.prompts(input, signal)
      if (signal.aborted) return
      if (typeof data !== 'string' || !data.trim() || data.length > 16000)
        throw Error('拟稿为空或过长，请调整目标，也可以使用本地追问。')
      candidate.value = data
      fromModel = true
    } catch (e) {
      if (!signal.aborted) warning.value = e instanceof Error && e.message
        ? e.message : '拟稿未完成，未自动重试。可以使用本地追问。'
    } finally {
      if (!signal.aborted) {
        pending.value = false
        controller = undefined
      }
    }
  }
  return { includeMemory, candidate, pending, warning, choose, ask }
}
