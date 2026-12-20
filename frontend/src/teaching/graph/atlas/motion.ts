import { computed, onMounted, onUnmounted, ref } from 'vue'

// Optional preference is kept in memory for the current teaching page session.
const requested = ref<boolean>()
export function useGraphMotion() {
  const media = window.matchMedia?.('(prefers-reduced-motion: reduce)')
  const reduce = ref(!!media?.matches)
  const hidden = ref(document.hidden)
  const enabled = computed(() => requested.value ?? !reduce.value)
  const moving = computed(() => !hidden.value && enabled.value)
  function update() {
    reduce.value = !!media?.matches
    if (reduce.value) requested.value = false
  }
  function visibility() {
    hidden.value = document.hidden
  }
  onMounted(() => {
    media?.addEventListener?.('change', update)
    document.addEventListener('visibilitychange', visibility)
  })
  onUnmounted(() => {
    media?.removeEventListener?.('change', update)
    document.removeEventListener('visibilitychange', visibility)
  })
  return {
    moving,
    enabled,
    toggle: () => {
      requested.value = !enabled.value
    },
  }
}
