<script setup lang="ts" generic="T extends string | number">
import { computed, ref } from 'vue'
import { ElIcon, ElOption, ElSelect } from 'element-plus'
import { Search } from '@element-plus/icons-vue'

const props = defineProps<{
  label: string
  modelValue?: T
  options: { value: T; label: string }[]
  placeholder?: string
  disabled?: boolean
}>()
const emit = defineEmits<{
  'update:modelValue': [value: T]
  change: [value: T]
  focus: [event: FocusEvent]
}>()
const popperOptions = { modifiers: [{ name: 'preventOverflow', options: { padding: 10, altAxis: true, tether: false } }] }
const emptyValues = [null, undefined]
const control = ref<InstanceType<typeof ElSelect>>()
const searchable = computed(() => props.options.length > 8)
// Keep the first match selectable with Enter when a previous query had no matches.
const keyword = ref('')
const visibleOptions = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  if (!searchable.value || !query) return props.options
  return props.options.filter(option => option.label.toLowerCase().includes(query))
})
const noResults = '没有匹配项，试试其他关键词'
const emptyOption = { noMatch: true }
function filter(query: string) { keyword.value = query }
defineExpose({ focus: () => control.value?.focus() })
</script>

<template>
  <ElSelect
    ref="control"
    class="teaching-select"
    popper-class="teaching-options"
    :aria-label="label"
    :model-value="modelValue"
    :empty-values="emptyValues"
    :disabled="disabled"
    :placeholder="placeholder ?? '请选择'"
    :filterable="searchable"
    :default-first-option="searchable"
    :filter-method="filter"
    @visible-change="open => { if (!open) filter('') }"
    :show-arrow="false"
    :offset="6"
    :popper-options="popperOptions"
    no-data-text="暂无可选项"
    @update:model-value="emit('update:modelValue', $event)"
    @change="emit('change', $event)"
    @focus="emit('focus', $event)"
  >
    <template v-if="searchable && modelValue == null" #prefix><ElIcon aria-hidden="true"><Search /></ElIcon></template>
    <ElOption v-if="keyword && !visibleOptions.length" :value="emptyOption" :label="noResults" disabled />
    <ElOption v-for="option in visibleOptions" :key="option.value" :value="option.value" :label="option.label" />
  </ElSelect>
</template>
