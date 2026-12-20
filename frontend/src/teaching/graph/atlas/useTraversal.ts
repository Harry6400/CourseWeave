import { computed, onUnmounted, ref, watch, type ComputedRef } from 'vue'
import type { Ripple } from './ripple'

/** Keep a whole wave visible if it fits, otherwise centre the suggested branch. */
export function layerScroll(positions: number[], top: number, height: number, extent: number) {
  if (!positions.length || height <= 0 || height >= extent) return 0
  const low = Math.min(...positions)
  const high = Math.max(...positions)
  const fits = high - low + 46 <= height
  const target = fits ? (low + high) / 2 : positions[0]
  const min = fits ? low : target
  const max = fits ? high : target
  if (min >= top + 22 && max <= top + height - 22) return top
  return Math.max(0, Math.min(extent - height, target - height / 2))
}

/** Pause at a layer boundary. Replacing the graph, topic or class invalidates playback. */
export function useTraversal(route: ComputedRef<Ripple | undefined>, moving: ComputedRef<boolean>) {
  const step = ref(0)
  const playing = ref(false)
  const total = computed(() => Math.max(0, (route.value?.layers.length ?? 1) - 1))
  const current = computed(() => route.value?.layers[step.value] ?? [])
  let handle: number | undefined
  function seek(level: number) {
    playing.value = false
    step.value = Math.max(0, Math.min(total.value, level))
  }
  function togglePlay() {
    if (playing.value) {
      playing.value = false
      return
    }
    if (step.value === total.value) step.value = 1
    playing.value = true
  }
  watch(
    route,
    (next) => {
      step.value = next && !next.issue && total.value ? 1 : 0
      playing.value = !!next && !next.issue && moving.value && total.value > 1
    },
    { immediate: true },
  )
  watch(
    [playing, step, moving],
    () => {
      window.clearTimeout(handle)
      if (step.value >= total.value) playing.value = false
      if (!playing.value || !moving.value) return
      handle = window.setTimeout(() => {
        step.value++
      }, 1900)
    },
    { immediate: true },
  )
  onUnmounted(() => window.clearTimeout(handle))
  return { step, playing, total, current, seek, togglePlay }
}
