import { ref, type Ref } from 'vue'

export function useFieldFeedback(formRoot: Ref<HTMLFormElement | undefined>) {
  const errorMessage = ref('')
  const invalid = ref('')
  function clearError() {
    errorMessage.value = ''
    invalid.value = ''
  }
  function focusField(name: string) {
    const el = formRoot.value?.elements.namedItem(name)
    if (el instanceof HTMLElement) el.focus()
  }
  function flag(name: string, message: string) {
    invalid.value = name
    errorMessage.value = message
    focusField(name)
  }
  function feedback(name: string) {
    return {
      'aria-required': true,
      'aria-invalid': invalid.value === name || undefined,
      'aria-describedby': invalid.value === name ? 'auth-problem' : undefined,
    } as const
  }
  return { errorMessage, clearError, focusField, flag, feedback }
}
