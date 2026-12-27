import { ref } from 'vue'
import { afterEach, expect, it } from 'vitest'
import { useFieldFeedback } from '../src/views/auth/fieldFeedback'

afterEach(() => document.body.replaceChildren())

it('directs validation feedback to the correct field and removes it on edit', () => {
  const formRoot = ref<HTMLFormElement>()
  const { flag, errorMessage, clearError, feedback } = useFieldFeedback(formRoot)
  const form = document.createElement('form')
  form.innerHTML = '<select name="school"></select><input name="email"><input name="password">'
  document.body.append(form)
  formRoot.value = form
  for (const name of ['school', 'email', 'password']) {
    flag(name, '请填写')
    expect(document.activeElement).toBe(form.elements.namedItem(name))
    expect(feedback(name)['aria-describedby']).toBe('auth-problem')
    expect(feedback(name)['aria-invalid']).toBe(true)
    expect(feedback('another')['aria-invalid']).toBeUndefined()
    expect(errorMessage.value).toBe('请填写')
    clearError()
    expect(feedback(name)['aria-describedby']).toBeUndefined()
    expect(errorMessage.value).toBe('')
  }
})
