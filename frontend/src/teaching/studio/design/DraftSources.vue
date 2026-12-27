<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { ProbeCitation } from '../../api/grounding'
import type { EditionSummary } from '../../api/editions'
import type { Draft } from '../lesson'
import { useTeachingChanges } from '../../flow/changes'
import { mentionsEdition } from '../../flow/noteReference'
import { isDraft, readScope, retiredEditionIds } from '../../resource/scope'
import CitationReader from '../../resource/CitationReader.vue'

const props = defineProps<{
  api: { courseId: number; classId: number }
  revision: number
  version: number
  files: { id: number }[]
  versions: ReadonlyMap<number, EditionSummary>
}>()
defineEmits<{ refresh: [] }>()
const draft = defineModel<Draft>({ required: true })
const outdated = ref(false)
useTeachingChanges(changes => {
  if (changes.has('graph') || changes.has('materials') || changes.has('classes')) outdated.value = true
})
watch(() => props.versions, () => { outdated.value = false })
const visible = computed(() => new Set(props.files.map(f => f.id)))
const retired = computed(() => retiredEditionIds(props.versions.values()))
function fileProblem(id: number) {
  if (retired.value.has(id)) return '资料已换版'
  const scope = readScope(props.versions.get(id), props.api.courseId)
  if (scope !== '*' && !scope.includes(props.api.classId)) return '本班不可见'
  return visible.value.has(id) ? '' : '本班清单中未找到，请刷新核对'
}
const missing = computed(() => draft.value.resourceIds.filter(id => fileProblem(id)))
function passage(c: ProbeCitation) {
  return ' · 资料 #' + c.resourceId + '\n引文 · ' + c.quote.replace(/\r\n/g, '\n') + '\n'
}
function problem(c: ProbeCitation) {
  const file = fileProblem(c.resourceId)
  if (file) return file
  const row = props.versions.get(c.resourceId)
  if (!row || row.revision !== c.revision || (row.citationVersion ?? row.version) !== c.version) return '资料或确认内容已更新'
  if (draft.value.graphVersion !== props.version) return '请先核对最新图谱'
  if (!mentionsEdition(draft.value.probes, c.resourceId, c.revision, c.quote)) return '追问中的引文或版次已修改或移除'
  return ''
}
function canRevisit(c: ProbeCitation) {
  const row = props.versions.get(c.resourceId)
  if (!row?.restorable || isDraft(row) || row.revision !== c.revision ||
      (row.citationVersion ?? row.version) !== c.version) return false
  const scope = readScope(row, props.api.courseId)
  return scope !== '*' && !scope.includes(props.api.classId)
}
const notes = computed(() => (draft.value.citations ?? []).map(c => ({ c, reason: problem(c), history: canRevisit(c) })))
const reading = shallowRef<{ source: ProbeCitation; history: boolean }>()
const request = computed(() => {
  const c = reading.value?.source
  if (!c) return
  const { resourceId: id, revision, version, fragmentNumber: fragment, nodeId } = c
  const { courseId, classId } = props.api
  return { courseId, classId, graphVersion: draft.value.graphVersion, id, revision, version, fragment, nodeId }
})
let generation = 0
function reset() {
  generation++
  reading.value = undefined
}
watch([draft, () => props.api, () => props.revision, () => props.version, () => props.versions,
  () => draft.value.probes, () => draft.value.graphVersion, () => draft.value.citations,
  () => draft.value.resourceIds.join(',')], reset, { flush: 'sync' })
onBeforeUnmount(reset)

async function detach(c: ProbeCitation) {
  const start = generation
  const ok = await ElMessageBox.confirm(
    '保留追问和手改文字，把对应的“引文”标成“摘录”。这段文字将不再随资料复核，附件保持不变。',
    '将资料 #' + c.resourceId + ' 的出处转为教师笔记？',
    { autofocus: false, confirmButtonText: '转为笔记', cancelButtonText: '取消' },
  ).then(() => true, () => false)
  if (!ok || start !== generation || !draft.value.citations?.includes(c)) return
  const kept = draft.value.citations.filter(row => row !== c)
  const marker = passage(c)
  if (!kept.some(row => passage(row) === marker)) {
    const text = draft.value.probes.replace(/\r\n/g, '\n') + '\n'
    draft.value.probes = text.replaceAll(marker, () => marker.replace('\n引文 · ', '\n摘录 · ')).slice(0, -1)
  }
  if (kept.length) draft.value.citations = kept
  else delete draft.value.citations
  ElMessage.success('已转为教师笔记，请核对并保存本班记录')
}
</script>

<template>
  <section v-if="notes.length || missing.length || (outdated && draft.resourceIds.length)" aria-label="追问出处与附件">
    <header><b>追问出处与附件</b>
      <el-button link type="primary" @click="$emit('refresh')">刷新资料和图谱，保留修改</el-button>
    </header>
    <p v-if="outdated" role="alert">其他窗口更新了资料、图谱或班级，请刷新后核对再保存。</p>
    <p v-if="notes.length">保存修改时会复核下列出处。若原文有变化，可重新检索，或将旧引文转成笔记。</p>
    <div v-for="id in missing" :key="id" role="alert">
      附件 #{{ id }} · {{ fileProblem(id) }}
      <el-button link type="primary" @click="draft.resourceIds = draft.resourceIds.filter(x => x !== id)">移除此附件</el-button>
    </div>
    <article v-for="({ c, reason, history }, i) in notes" :key="i">
      <b>资料 #{{ c.resourceId }} · 第 {{ c.revision }} 版 · 片段 {{ c.fragmentNumber }}</b>
      <span v-if="reason" role="alert">{{ reason }}</span>
      <p>{{ c.quote }}</p>
      <el-button link type="primary" @click="reading = { source: c, history }">
        {{ history ? '回看旧版原文' : '核对原文' }}
      </el-button>
      <el-button link @click="detach(c)">转为教师笔记</el-button>
    </article>
    <CitationReader v-if="request" :request="request" :expected-quote="reading?.source.quote" :teacher-history="reading?.history"
      return-label="返回追问" @close="reading = undefined" />
  </section>
</template>

<style scoped>
section { margin-bottom: 12px; line-height: 1.6; font-size: 13px; overflow-wrap: anywhere }
header { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 6px }
article { border-top: 1px solid var(--el-border-color-lighter); padding: 8px 0 }
p { margin: 4px 0; white-space: pre-wrap; color: var(--el-text-color-regular) }
[role="alert"] { display: block; color: #915014; margin: 4px 0 }
</style>
