import { computed, shallowRef, watch, type Ref } from 'vue'
import type { Draft } from '../lesson'

interface Scope {
  api: object
  version: number
  revision?: number
}

/** One reversible edit per field. A subsequent edit, including a manual revert, retires it. */
export function useDraftUndo<K extends 'probes' | 'resourceIds'>(scope: Scope, draft: Ref<Draft>, field: K) {
  const previous = shallowRef<{ value: Draft[K]; citations?: Draft['citations'] }>()
  watch([draft, () => scope.api, () => scope.version, () => scope.revision,
    () => field === 'probes' ? draft.value.citations : undefined,
    () => draft.value.graphVersion, () => draft.value[field]], () => {
    previous.value = undefined
  }, { flush: 'sync' })
  // File selectors can mutate the same array in place.
  if (field === 'resourceIds') watch(() => draft.value.resourceIds.join(','), () => {
    previous.value = undefined
  }, { flush: 'sync' })

  function apply(next: Draft[K], citations?: Draft['citations']) {
    const before = draft.value[field]
    const prior = draft.value.citations
    draft.value[field] = next
    if (field === 'probes' && citations) draft.value.citations = citations
    previous.value = { value: Array.isArray(before) ? before.slice() as Draft[K] : before, citations: prior }
  }
  function undo() {
    const saved = previous.value
    if (!saved) return
    draft.value[field] = saved.value
    if (field === 'probes') {
      if (saved.citations) draft.value.citations = saved.citations
      else delete draft.value.citations
    }
    previous.value = undefined
  }
  return { apply, undo, available: computed(() => previous.value !== undefined) }
}
