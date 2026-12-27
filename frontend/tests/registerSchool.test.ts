import { mount, flushPromises } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus from 'element-plus'
import { it, expect, vi } from 'vitest'
import RegisterView from '../src/views/auth/RegisterView.vue'

vi.mock('../src/stores/user', () => ({ useUserStore: () => ({ register: vi.fn() }) }))
vi.mock('../src/api/auth', () => ({ sendVerificationCode: vi.fn() }))

it('focuses the school combobox, clears its warning on selection and advances to the teacher number', async () => {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: ['/register', '/login'].map(path => ({ path, component: RegisterView })),
  })
  await router.push('/register')
  const page = mount(RegisterView, { attachTo: document.body, global: { plugins: [router, ElementPlus] } })
  try {
    await flushPromises()
    const school = page.get('input#school[role=combobox]')
    await page.get('form').trigger('submit')
    expect(document.activeElement).toBe(school.element)
    expect(school.attributes('aria-required')).toBe('true')
    expect(school.attributes('aria-invalid')).toBe('true')
    expect(school.attributes('aria-describedby')).toBe('auth-problem')
    await page.get('.school-picker .el-select__wrapper').trigger('click')
    await flushPromises()
    const list = document.querySelectorAll<HTMLElement>('.auth-school-options [role=option]')
    expect(list.length).toBe(7)
    list[0]!.click()
    await flushPromises()
    expect(page.get('.school-picker').text()).toContain('东北大学')
    expect(school.attributes('aria-invalid')).toBeUndefined()
    expect(school.attributes('aria-describedby')).toBeUndefined()
    expect(page.find('#auth-problem').exists()).toBe(false)
    await page.get('form').trigger('submit')
    expect(document.activeElement).toBe(page.get('#identifier').element)
  } finally {
    page.unmount()
    document.body.replaceChildren()
  }
})
