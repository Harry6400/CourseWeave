import { afterEach, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { defineComponent, provide } from 'vue'
import ElementPlus from 'element-plus'
import TeacherMessages from '../src/views/teacher/TeacherMessagesView.vue'
import { inboxUpdate, useTeacherInbox } from '../src/views/teacher/teacherInbox'

const api = vi.hoisted(() => ({
  get: vi.fn(), put: vi.fn(), getConversations: vi.fn(),
  getConversation: vi.fn(), markConversationAsRead: vi.fn(),
}))
vi.mock('../src/api/request', () => ({ default: api }))
vi.mock('../src/api/messages', () => api)
vi.mock('../src/api/teacherStudents', () => ({ getTeachingRoster: async () => [] }))
enableAutoUnmount(afterEach)
afterEach(() => {
  vi.useRealTimers()
  vi.resetAllMocks()
})

const contacts = [2, 3].map(userId => ({ userId, userName: '同学' + userId, unreadCount: 0 }))
const incoming = [{ ...contacts[0], lastMessage: '回复', unreadCount: 1 }, contacts[1]]
function inbox() {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  api.getConversations.mockResolvedValue({ data: contacts })
  api.getConversation.mockResolvedValue({ data: [] })
  api.get.mockResolvedValue({ data: contacts })
  return mount(defineComponent({
    setup() {
      const { unread, refresh, update } = useTeacherInbox(() => '/teacher/messages')
      provide(inboxUpdate, update)
      provide('refreshUnreadCount', refresh)
      return { unread }
    },
    components: { TeacherMessages },
    template: '<div>{{unread}}<TeacherMessages /></div>',
  }), { attachTo: document.body, global: { plugins: [ElementPlus] } })
}

it('recovers on reconnect, keeps the draft and acknowledges only received messages', async () => {
  const page = inbox()
  await flushPromises()
  await page.get('.list-item').trigger('click')
  await flushPromises()
  await page.get('textarea').setValue('草稿')
  api.get.mockRejectedValueOnce(new Error('offline'))
  await vi.advanceTimersByTimeAsync(2000)
  api.get.mockResolvedValueOnce({ data: incoming })
    .mockResolvedValueOnce({ data: [{ id: 7, senderId: 2, content: '回复', isRead: false }] })
  window.dispatchEvent(new Event('online'))
  await flushPromises()
  expect(page.get('.bubble-content').text()).toBe('回复')
  expect(page.get('textarea').element.value).toBe('草稿')
  expect(api.put).toHaveBeenCalledWith('/api/messages/7/read', undefined, { skipGlobalErrorMessage: true })
  page.unmount()
  const count = api.get.mock.calls.length
  await vi.advanceTimersByTimeAsync(10000)
  expect(api.get).toHaveBeenCalledTimes(count)
})

it('drops a late response when the teacher switches conversations', async () => {
  const page = inbox()
  await flushPromises()
  await page.get('.list-item').trigger('click')
  await flushPromises()
  let finish!: (result: unknown) => void
  api.get.mockResolvedValueOnce({ data: incoming })
    .mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
  await vi.advanceTimersByTimeAsync(2000)
  expect(api.get.mock.calls.at(-1)?.[0]).toBe('/api/messages/conversation/2')
  await page.findAll('.list-item')[1]!.trigger('click')
  await flushPromises()
  finish({ data: [{ id: 7, senderId: 2, content: '回复', isRead: false }] })
  await flushPromises()
  expect(page.get('h3').text()).toBe('同学3')
  expect(page.find('.bubble-content').exists()).toBe(false)
  expect(api.put).not.toHaveBeenCalled()
})
