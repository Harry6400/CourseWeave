import { onMounted, onUnmounted } from 'vue'

const causes = ['graph', 'materials', 'studio', 'classes'] as const
export type TeachingChange = (typeof causes)[number]
const topic = 'courseweave.teaching.invalidate.v1'

// Broadcast only a dirty flag. Never send names, authentication, lesson content or even IDs.
// Each tab re-reads under its own session, course and class permissions.
function channel() {
  try {
    if (typeof window !== 'undefined' && window.location.protocol !== 'file:' && window.BroadcastChannel)
      return new window.BroadcastChannel(topic)
  } catch {
    /* Background synchronization is optional. */
  }
}

export function publishTeachingChange(cause: TeachingChange) {
  const bus = channel()
  try {
    bus?.postMessage(cause)
  } catch {
    /* A closed browsing context must not turn a successful write into a failed save. */
  } finally {
    bus?.close()
  }
}

export function useTeachingChanges(receive: (changes: ReadonlySet<TeachingChange>) => void) {
  let bus: BroadcastChannel | undefined
  const pending = new Set<TeachingChange>()
  let timer: number | undefined
  function flush() {
    if (document.hidden || !pending.size) return
    const changes = new Set(pending)
    pending.clear()
    receive(changes)
  }
  onMounted(() => {
    bus = channel()
    if (!bus) return
    bus.onmessage = ({ data }) => {
      if (!causes.includes(data)) return
      pending.add(data)
      window.clearTimeout(timer)
      timer = window.setTimeout(flush, 160)
    }
    document.addEventListener('visibilitychange', flush)
  })
  onUnmounted(() => {
    bus?.close()
    window.clearTimeout(timer)
    document.removeEventListener('visibilitychange', flush)
  })
}
