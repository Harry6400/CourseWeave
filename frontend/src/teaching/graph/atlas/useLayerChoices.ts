import { computed, ref, watch, type ComputedRef } from 'vue'
import { code, type Index } from '../topology'

const pageSize = 40

/** Bound the rendered buttons, never the search domain or the set of reachable paths. */
export function useLayerChoices(current: ComputedRef<number[]>, index: () => Index) {
  const query = ref('')
  const page = ref(0)
  const matched = computed(() => {
    const key = query.value.trim().toLowerCase()
    if (!key) return current.value
    const nodes = index().byId
    return current.value.filter((id) => {
      const n = nodes.get(id)
      return n && (n.nodeName.toLowerCase().includes(key) || code(n).toLowerCase().includes(key))
    })
  })
  watch(current, () => { query.value = '' })
  watch([current, query], () => { page.value = 0 })
  const choices = computed(() => matched.value.slice(page.value * pageSize, (page.value + 1) * pageSize))
  const ranges = computed(() =>
    Array.from({ length: Math.ceil(matched.value.length / pageSize) }, (_, i) =>
      (i * pageSize + 1) + '–' + Math.min((i + 1) * pageSize, matched.value.length),
    ),
  )
  return { query, page, choices, ranges, pageSize, matched }
}
