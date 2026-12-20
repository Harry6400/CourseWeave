import { mount } from '@vue/test-utils'
import { defineComponent } from 'vue'
import { afterEach, expect, it, vi } from 'vitest'
import { publishTeachingChange, useTeachingChanges } from '../../src/teaching/flow/changes'
const channels = new Set<Bus>()
const sent: unknown[] = []
class Bus {
  onmessage?: (event: { data: unknown }) => void
  constructor() {
    channels.add(this)
  }
  postMessage(data: unknown) {
    sent.push(data)
    for (const entry of channels) if (entry !== this) entry.onmessage?.({ data })
  }
  close() {
    channels.delete(this)
  }
}
afterEach(() => {
  channels.clear()
  sent.length = 0
  vi.useRealTimers()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})
it('only broadcasts change categories, defers hidden updates and coalesces refreshes', () => {
  vi.useFakeTimers()
  vi.stubGlobal('BroadcastChannel', Bus)
  const hidden = vi.spyOn(document, 'hidden', 'get').mockReturnValue(true)
  const fn = vi.fn()
  const wrapper = mount(
    defineComponent({
      setup() {
        useTeachingChanges(fn)
        return () => null
      },
    }),
  )
  try {
    publishTeachingChange('materials')
    publishTeachingChange('studio')
    publishTeachingChange('materials')
    expect(sent).toEqual(['materials', 'studio', 'materials'])
    const foreign = new Bus()
    foreign.postMessage({ type: 'graph' })
    foreign.close()
    vi.advanceTimersByTime(200)
    expect(fn).not.toHaveBeenCalled()
    hidden.mockReturnValue(false)
    document.dispatchEvent(new Event('visibilitychange'))
    expect(fn).toHaveBeenCalledWith(new Set(['materials', 'studio']))
    publishTeachingChange('graph')
    vi.advanceTimersByTime(159)
    expect(fn).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(1)
    expect(fn).toHaveBeenLastCalledWith(new Set(['graph']))
    publishTeachingChange('classes')
  } finally {
    wrapper.unmount()
  }
  vi.advanceTimersByTime(500)
  expect(fn).toHaveBeenCalledTimes(2)
  expect(channels.size).toBe(0)
})
it('tolerates disabled channels without breaking save', () => {
  vi.stubGlobal(
    'BroadcastChannel',
    class {
      constructor() {
        throw Error('disabled')
      }
    },
  )
  expect(() => publishTeachingChange('studio')).not.toThrow()
})
