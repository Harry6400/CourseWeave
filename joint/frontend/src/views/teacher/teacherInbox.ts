import { onMounted, onUnmounted, ref, watch, type InjectionKey, type Ref } from 'vue'
import request from '../../api/request'
import type { Conversation, Message } from '../../api/messages'

type Update = (items: Conversation[]) => Promise<void>
export const inboxUpdate: InjectionKey<Ref<Update | undefined>> = Symbol('teacherInbox')
const quiet = { skipGlobalErrorMessage: true }

export async function fetchThread(id: number) {
  return (await request.get<unknown, { data: Message[] }>(`/api/messages/conversation/${id}`, quiet)).data
}
export function readMessage(id: number) {
  return request.put(`/api/messages/${id}/read`, undefined, quiet)
}

export function useTeacherInbox(path: () => string) {
  const unread = ref(0)
  const update = ref<Update>()
  let timer: number | undefined
  let stopped = false
  let running = false
  let pending = false

  async function refresh() {
    window.clearTimeout(timer)
    if (stopped || document.hidden) return
    if (running) {
      pending = true
      return
    }
    running = true
    try {
      const { data } = await request.get<unknown, { data: Conversation[] }>('/api/messages', quiet)
      if (stopped || document.hidden || pending) return
      const items = data || []
      unread.value = items.reduce((sum, item) => sum + Number(item.unreadCount || 0), 0)
      await update.value?.(items)
    } catch {
      // Keep the previous snapshot on transient failures. The next tick retries.
    } finally {
      running = false
      if (!stopped && !document.hidden) {
        timer = window.setTimeout(refresh, pending ? 0 : path() === '/teacher/messages' ? 2000 : 10000)
      }
      pending = false
    }
  }

  onMounted(() => {
    void refresh()
    document.addEventListener('visibilitychange', refresh)
    window.addEventListener('online', refresh)
  })
  watch(path, refresh)
  onUnmounted(() => {
    stopped = true
    window.clearTimeout(timer)
    document.removeEventListener('visibilitychange', refresh)
    window.removeEventListener('online', refresh)
  })
  return { unread, update, refresh }
}
