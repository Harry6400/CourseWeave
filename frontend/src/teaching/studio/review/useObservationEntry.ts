import { computed, nextTick, ref, useTemplateRef, watch, type Ref } from 'vue'
import { ElMessage } from 'element-plus'
import { dimensions, type Notebook, type Observation } from '../lesson'
import type { ClassroomChange } from './classroomSave'

interface Context { task: string; topic: string }

/** An unfinished observation is not an observation in the notebook. Keep it local until recorded. */
export function useObservationEntry(
  book: Ref<Notebook>,
  context: Readonly<Ref<Context>>,
  save: (change: ClassroomChange) => void,
) {
  const heading = useTemplateRef<HTMLElement>('heading')
  const edit = ref<Observation>()
  function blank(): Observation {
    return { ...context.value, alias: '', help: '尚未说明', facts: '', date: '',
      levels: dimensions.map(() => '待核实') }
  }
  const obs = ref<Observation>(blank())
  const baseline = ref(JSON.stringify(obs.value))
  const pendingObservation = computed(() => JSON.stringify(obs.value) !== baseline.value)
  function clear() {
    edit.value = undefined
    obs.value = blank()
    baseline.value = JSON.stringify(obs.value)
  }
  watch([book, context], () => {
    if (!pendingObservation.value && !edit.value) clear()
  })
  function focus() {
    void nextTick(() => heading.value?.focus())
  }
  function revise(row: Observation) {
    if (pendingObservation.value) return
    obs.value = { ...row, levels: [...row.levels] }
    baseline.value = JSON.stringify(obs.value)
    edit.value = row
    focus()
  }
  function remove(row: Observation) {
    const index = book.value.observations.indexOf(row)
    if (index < 0 || (edit.value === row && pendingObservation.value)) return
    book.value.observations.splice(index, 1)
    if (row.id) book.value.practice.retests = book.value.practice.retests.filter(item => item.source !== row.id)
    if (edit.value === row) clear()
    save({ kind: 'observations', removed: row.id })
  }
  function observe() {
    const row = obs.value
    if (![row.topic, row.task, row.alias, row.facts].every(v => v.trim())) {
      ElMessage.warning('请填写作业、知识点、匿名代号和实际证据')
      return
    }
    const index = edit.value ? book.value.observations.indexOf(edit.value) : -1
    if (edit.value && index < 0) {
      ElMessage.warning('原观察已变化，请核对后重新更正。')
      return
    }
    const entry = { ...row, alias: row.alias.trim(), id: edit.value?.id,
      correction: edit.value?.correction, date: new Date().toLocaleString() }
    if (index >= 0) book.value.observations.splice(index, 1, entry)
    else book.value.observations.unshift(entry)
    clear()
    save({ kind: 'observations' })
    return row.task
  }
  return { obs, edit, pendingObservation, focus, clear, remove, revise, observe }
}
