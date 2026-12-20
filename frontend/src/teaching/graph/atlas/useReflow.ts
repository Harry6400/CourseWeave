import { onBeforeUnmount, watch, type Ref, type WatchSource } from 'vue'

// Snapshot before Vue patches the DOM. Use data-motion-id so the same knowledge
// point can also travel between a side button and the central link on the desk.
export function useReflow(
  root: Ref<HTMLElement | undefined>,
  source: WatchSource,
  moving: Ref<boolean>,
  scale?: Ref<number>,
) {
  let before = new Map<string, DOMRect>()
  const running = new Set<Animation>()
  function stop() {
    running.forEach((a) => a.cancel())
    running.clear()
    before.clear()
  }
  function targets() {
    return Array.from(root.value?.querySelectorAll<HTMLElement>('[data-motion-id]') ?? [])
  }
  watch(
    source,
    () => {
      if (!moving.value) return
      const rects = targets().map((el) => [el.dataset.motionId!, el.getBoundingClientRect()] as const)
      stop()
      before = new Map(rects)
    },
    { flush: 'pre' },
  )
  watch(
    source,
    () => {
      if (!before.size || !moving.value) return
      const ratio = scale?.value || 1
      const moves = targets().map((el) => ({
        el,
        old: before.get(el.dataset.motionId!),
        next: el.getBoundingClientRect(),
      }))
      before.clear()
      for (const { el, old, next } of moves) {
        if (!el.animate || !next.width) continue
        const from = old?.width
          ? {
              translate:
                (old.x + old.width / 2 - next.x - next.width / 2) / ratio +
                'px ' +
                (old.y + old.height / 2 - next.y - next.height / 2) / ratio +
                'px',
              scale: '0.92',
            }
          : { opacity: 0, scale: '0.85' }
        const animation = el.animate([from, { translate: '0px 0px', scale: '1', opacity: 1 }], {
          duration: 410,
          easing: 'cubic-bezier(.2,.82,.22,1)',
        })
        running.add(animation)
        animation.onfinish = animation.oncancel = () => running.delete(animation)
      }
    },
    { flush: 'post' },
  )
  watch(moving, (enabled) => {
    if (!enabled) stop()
  })
  onBeforeUnmount(stop)
  return stop
}
