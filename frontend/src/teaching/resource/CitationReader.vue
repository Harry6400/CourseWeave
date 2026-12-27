<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import { classCitation, edition, editions, type ClassCitation, type Hit } from '../api/editions'
import { useTeachingChanges } from '../flow/changes'
import { isManagedContent } from '../api/materialContent'
import PdfCitation from './PdfCitation.vue'
import { errorMessage, useMaterialSource } from './materialSource'
import { confirmedSources, historicalSources, type CitationRequest } from './citation'

const props = defineProps<{ request: CitationRequest; expectedQuote?: string; returnLabel?: string; teacherHistory?: boolean }>()
const emit = defineEmits<{ close: []; unavailable: [] }>()
const closed = shallowRef<CitationRequest>()
const active = computed(() => props.request === closed.value ? undefined : props.request)
function close() {
  if (!active.value) return
  closed.value = props.request
  emit('close')
}
const item = shallowRef<Pick<ClassCitation, 'id' | 'revision' | 'fileName' | 'fileUrl'>>()
const matches = shallowRef<Hit[]>([])
const selected = shallowRef<Hit>()
const error = ref('')
const refresh = ref(0)
useTeachingChanges((changes) => {
  if (changes.has('materials') || changes.has('classes') || changes.has('graph')) refresh.value++
})
watch([active, refresh, () => props.expectedQuote, () => props.teacherHistory], async ([request, , quote, history], _, cleanup) => {
  const controller = new AbortController()
  cleanup(() => controller.abort())
  item.value = undefined
  matches.value = []
  selected.value = undefined
  error.value = ''
  if (!request) return
  try {
    // Only a deliberate history action uses teacher endpoints. A denied classroom read never falls back.
    if (history) {
      const [list, detail] = await Promise.all([editions(request.courseId), edition(request.courseId, request.id)])
      if (controller.signal.aborted) return
      matches.value = historicalSources(request, list.data.find(row => row.id === request.id), detail.data, quote)
      item.value = detail.data
    } else {
      const { data } = await classCitation(request, controller.signal)
      if (controller.signal.aborted) return
      matches.value = confirmedSources(request, data, quote)
      item.value = data
    }
    if (matches.value.length === 1) selected.value = matches.value[0]
  } catch (e) {
    if (controller.signal.aborted) return
    error.value = errorMessage(e, '无法核对当前引文，请刷新后重试。')
    emit('unavailable')
  }
}, { immediate: true, flush: 'sync' })

const pdf = computed(() => /\.pdf$/i.test(item.value?.fileName ?? ''))
const previewReason = computed(() => {
  const file = item.value
  const hit = selected.value
  if (!hit || !file) return
  if (!isManagedContent(file.fileUrl) || file.fileUrl !== '/api/resources/v1/editions/' + file.id + '/content')
    return '未找到与此版资料对应的原件预览地址。'
  if (pdf.value) {
    if (!Number.isSafeInteger(hit.number) || hit.number < 1) return '引文缺少有效的 PDF 页码。'
  } else if (/\.(mp4|webm|mov|m4v|ogg|ogv)$/i.test(file.fileName)) {
    if (hit.second == null || !Number.isSafeInteger(hit.second) || hit.second < 0)
      return '引文缺少有效的字幕时间，无法定位视频。'
  } else return '此格式暂不支持在这里定位原件。'
})
const { url, error: previewError, loading } = useMaterialSource(() =>
  selected.value && !previewReason.value ? item.value?.fileUrl : undefined,
)
</script>

<template>
  <el-dialog v-if="active" :model-value="true" :title="teacherHistory ? '教师回看旧版原文' : '核对本班原文'" width="min(760px,95vw)" @close="close">
    <p v-if="teacherHistory">仅供教师回看。使用此出处备课前，请重新核对本班采用的版本。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-else-if="!item" role="status">正在核对资料版本和确认引文…</p>
    <section v-else aria-label="已确认引文">
      <strong>{{ item.fileName }} · 第 {{ item.revision }} 版</strong>
      <template v-if="matches.length > 1">
        <p>同版有多处确认引文，请选择要核对的位置。</p>
        <button v-for="(hit, i) in matches" :key="i" :aria-pressed="selected === hit" @click="selected = hit">
          {{ hit.location }} · {{ hit.quote }}
        </button>
      </template>
      <template v-if="selected">
        <p>{{ selected.name }} · {{ selected.location }}</p>
        <blockquote>{{ selected.context || selected.quote }}</blockquote>
        <p v-if="previewReason" role="status">{{ previewReason }}这里只显示已确认的原文摘录。</p>
        <p v-if="loading" role="status">正在打开原件…</p>
        <p v-if="previewError" role="alert">{{ previewError }}</p>
        <PdfCitation v-if="url && pdf" :url="url" :page="selected.number" />
        <video v-else-if="url" :key="selected.number" controls :src="url + '#t=' + selected.second" />
      </template>
    </section>
    <template #footer><el-button @click="close">{{ returnLabel || '返回资料列表' }}</el-button></template>
  </el-dialog>
</template>

<style scoped>
blockquote { white-space: pre-wrap; overflow-wrap: anywhere; margin: 12px 0; }
button { display: block; text-align: left; margin: 6px 0; cursor: pointer; }
button[aria-pressed='true'] { font-weight: bold; }
object, video { width: 100%; height: min(46vh, 440px); }
</style>
