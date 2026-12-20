import { computed, onBeforeUnmount, ref, shallowRef, watch, type Ref } from 'vue'
import type { EvidenceMatches, EvidenceSource, GroundedQuestion, grounding } from '../../api/grounding'
import { useTeachingChanges } from '../../flow/changes'
import type { Draft } from '../lesson'

export interface PreparationScope {
  api: ReturnType<typeof grounding>
  version: number
  revision?: number
  activeCount: number
  files: { id: number }[]
}

function initialSource(data: EvidenceMatches, goal: string, topics: number[]) {
  if (data.partial !== false) return
  const direct = data.matches.filter(s => s.role === 'DIRECT' && topics.includes(s.nodeId))
  if (!goal.trim()) return direct[0]
  // The server checks the requested operation. Word overlap alone is insufficient.
  if (!data.suggestedKey || data.matches.filter(s => s.key === data.suggestedKey).length !== 1) return
  return direct.find(s => s.lexicalMatch === true && s.key === data.suggestedKey)
}

// The server key binds the teacher, class, graph, goal and passage. Also reject
// inconsistent display data if an older service returns a reused key.
function stillConfirmed(data: EvidenceMatches, sources: EvidenceSource[]) {
  return sources.every(source => data.matches.some(current =>
    current.key === source.key && current.nodeId === source.nodeId && current.resourceId === source.resourceId &&
    current.revision === source.revision && current.version === source.version &&
    current.fragmentNumber === source.fragmentNumber && current.quote === source.quote &&
    current.operation === source.operation && current.role === source.role))
}

export function useGrounding(props: PreparationScope, draft: Ref<Draft>) {
  const open = ref(false)
  const confirming = ref(false)
  const busy = ref<'search' | 'generate' | 'verify'>()
  const problem = ref('')
  const result = shallowRef<EvidenceMatches>()
  const selectionNote = ref('')
  const selectedKeys = ref<string[]>([])
  const generated = shallowRef<GroundedQuestion[]>([])
  const selected = computed(() => result.value?.matches.filter(s => selectedKeys.value.includes(s.key)) ?? [])
  const blocked = computed(() => {
    const d = draft.value
    if (d.graphVersion !== props.version) return '请先核对最新图谱'
    if (!d.knowledgeNodeIds.length) return '先关联一个知识点'
    if (d.knowledgeNodeIds.length > 100) return '一次最多检索 100 个知识点'
    if (props.activeCount !== d.knowledgeNodeIds.length) return '请移除已失效的知识点'
    if (d.goal.length > 16000) return '教学目标请控制在 16,000 字内'
    return ''
  })
  const canGenerate = computed(() =>
    result.value?.modelReady === true && !!draft.value.goal.trim() &&
    selected.value.length > 0 && selected.value.length <= 4 && !blocked.value && !busy.value
  )
  let controller: AbortController | undefined

  function reset() {
    controller?.abort()
    controller = undefined
    busy.value = undefined
    confirming.value = false
    selectedKeys.value = []
    generated.value = []
    result.value = undefined
    selectionNote.value = ''
    problem.value = ''
  }

  function unavailable() {
    reset()
    problem.value = '暂时无法核对所选原文，已撤下本轮建议。请重新检索，已有草稿保留。'
  }

  useTeachingChanges((changes) => {
    if (!open.value || !(changes.has('materials') || changes.has('graph') || changes.has('classes'))) return
    reset()
    problem.value = '教学资料、班级或图谱有更新，已撤下旧引文。请重新检索，已有草稿保留。'
  })
  watch([() => props.api, () => props.version, () => props.activeCount, () => props.files, draft,
    () => draft.value.graphVersion, () => draft.value.knowledgeNodeIds.join(','), () => draft.value.goal],
    () => { open.value = false }, { flush: 'sync' })
  watch(open, visible => { if (!visible) reset() }, { flush: 'sync' })
  watch([() => props.revision, () => draft.value.probes, () => draft.value.citations,
    () => draft.value.resourceIds.join(','), selectedKeys, generated],
    () => {
      if (busy.value !== 'verify') return
      controller?.abort()
      busy.value = undefined
      problem.value = '草稿或选择已变动，本次没有写入。请核对后再试。'
    }, { flush: 'sync' })
  watch(selectedKeys, () => {
    generated.value = []
    confirming.value = false
  }, { flush: 'sync' })
  onBeforeUnmount(reset)

  async function run(request: 'search' | 'generate' | { apply: () => void }) {
    if (busy.value || blocked.value) return
    const action = typeof request === 'object' ? 'verify' : request
    if (action === 'verify' && (!open.value || confirming.value || !selected.value.length || selected.value.length > 4)) return
    if (action === 'generate' && (!canGenerate.value || !confirming.value)) return
    if (action === 'search') reset()
    if (action === 'generate') generated.value = []
    const query = {
      graphVersion: props.version,
      knowledgeNodeIds: [...draft.value.knowledgeNodeIds],
      goal: draft.value.goal,
    }
    const sources = selected.value
    const keys = sources.map(s => s.key)
    open.value = true
    problem.value = ''
    busy.value = action
    controller = new AbortController()
    const { signal } = controller
    try {
      if (action !== 'generate') {
        const { data } = await props.api.search(query, signal)
        if (signal.aborted) return
        if (!Array.isArray(data?.matches) || !Array.isArray(data.uncovered) ||
            data.matches.some(s => typeof s?.key !== 'string' || !s.key.trim()) ||
            new Set(data.matches.map(s => s.key)).size !== data.matches.length)
          throw Error('本班资料暂时无法核对，请重新检索。')
        if (typeof request === 'object') {
          if (!stillConfirmed(data, sources)) return unavailable()
          busy.value = undefined
          request.apply()
          return
        }
        result.value = data
        const first = initialSource(data, query.goal, query.knowledgeNodeIds)
        if (first) selectedKeys.value = [first.key]
        if (!first && data.matches.length) {
          selectionNote.value = !data.suggestedKey && data.selectionNote
            ? data.selectionNote
            : '尚未核实目标操作，请阅读原文后手动勾选。'
        }
      } else {
        const { data } = await props.api.generate({ ...query, keys }, signal)
        if (signal.aborted) return
        if (!Array.isArray(data?.questions) || data.questions.length !== keys.length || data.questions.some((q, i) =>
          q?.key !== keys[i] || [q.prompt,q.expected,q.variation].some(text => typeof text !== 'string' || !text.trim())
        )) throw Error('模型回复与引文未能逐项对应，已保留本地建议。')
        generated.value = data.questions
      }
    } catch (e) {
      if (signal.aborted) return
      const status = (e as { response?: { status?: number } })?.response?.status
      const response = (e as { response?: { data?: { message?: unknown } } })?.response
      const detail = response?.data?.message
      const message = typeof detail === 'string' ? detail : e instanceof Error && !status ? e.message : ''
      // The shared request client unwraps business failures as Error(message) even on HTTP 200.
      const stale = /图谱已更新|资料已更新|资料已变化|重新检索并核对|已失效|已归档|不属于|无权|请仅选择本课/.test(message)
      if ((status && [401, 403, 404, 409].includes(status)) || stale) {
        reset()
        problem.value = '权限、图谱或资料已变化，请关闭窗口并刷新本班记录。'
      } else if (action === 'verify') {
        problem.value = '暂时无法复核本班资料，本次没有写入。请重试。'
      } else {
        problem.value = message || (action === 'search' ? '本班资料读取失败，请重试。' : '模型暂时无法拟稿，可继续使用本地建议。')
      }
    } finally {
      if (!signal.aborted) {
        busy.value = undefined
        confirming.value = false
      }
    }
  }

  return { open, confirming, busy, problem, blocked, result, selectionNote, selectedKeys, selected, generated,
    canGenerate, run, unavailable }
}
