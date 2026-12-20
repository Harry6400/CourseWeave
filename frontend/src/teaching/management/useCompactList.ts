import { onMounted, onUnmounted, ref, useTemplateRef } from 'vue'

// The desktop shell can expand or collapse without resizing the viewport.
export function useCompactList(resetSelection: () => void) {
  const host = useTemplateRef<HTMLElement>('host')
  const compact = ref(false)
  let observer: ResizeObserver | undefined
  onMounted(() => {
    if (!host.value || typeof ResizeObserver === 'undefined') return
    observer = new ResizeObserver(([entry]) => {
      if (!entry?.contentRect.width) return
      const small = entry.contentRect.width < 810
      if (small !== compact.value) {
        resetSelection()
        compact.value = small
      }
    })
    observer.observe(host.value)
  })
  onUnmounted(() => observer?.disconnect())
  return compact
}
