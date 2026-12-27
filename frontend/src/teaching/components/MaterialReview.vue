<script setup lang="ts">
import { ref, computed, watch, defineAsyncComponent } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { canBuildFrom } from '../resource/editionGraph'
import { publishTeachingChange } from '../flow/changes'
import { edition, saveHits, type Edition, type Hit } from '../api/editions'
import { getResourcePreview } from '../api/resources'
import { extractResourceKnowledge } from '../api/ai'
import { isDraft } from '../resource/scope'
import PdfCitation from '../resource/PdfCitation.vue'
import { downloadMaterial, errorMessage, useMaterialSource } from '../resource/materialSource'

const props = defineProps<{ courseId: number; record: Edition; readonly?: boolean }>()
const emit = defineEmits<{ close: []; updated: []; graph: [] }>()
const GraphImportDialog = defineAsyncComponent(() => import('./GraphImportDialog.vue'))
const importing = ref(false)
const graphImported = ref(false)
const pendingRead = ref<'SAVED' | 'LOCAL'>()
const pendingMatch = computed(() => graphImported.value || !!pendingRead.value)
const data = ref(props.record)
const selected = ref<number[]>([])
const purpose = ref('')
const busy = ref(false)
const previewText = ref('')
const focus = ref<Hit>()
const latest = computed(() => data.value.id === props.record.id)
const notice = ref('')
const error = ref('')
const original = ref(false)
const format = computed(() => {
  const name = data.value.fileName
  if (/\.pdf$/i.test(name)) return 'pdf'
  if (/\.(mov|mp4|m4v|webm|ogg|ogv)$/i.test(name)) return 'video'
  if (/\.(jpg|jpeg|png|gif|webp)$/i.test(name)) return 'image'
  if (/\.(py|txt|md|csv|ipynb|vtt|srt)$/i.test(name)) return 'text'
  return 'download'
})
const { url, loading, error: previewError } = useMaterialSource(() => original.value ? data.value.fileUrl : undefined)
const editable = computed(() => latest.value && !props.readonly && data.value.version != null)
// Display clips in playback order. Saving still uses positions in the server's original list.
const reviewItems = computed(() => {
  const items = data.value.hits.map((hit, position) => ({ hit, position }))
  if (format.value === 'video') items.sort((a, b) => (a.hit.second ?? Infinity) - (b.hit.second ?? Infinity))
  return items
})

const hitKey = (hit: Hit) => hit.nodeId + '-' + hit.number
const candidateKeys = computed(() => new Set(data.value.hits.map(hitKey)))
const confirmedKeys = computed(() => new Set(data.value.confirmed.map(hitKey)))
const confirmed = (hit: Hit) => confirmedKeys.value.has(hitKey(hit))
const originalPurpose = computed(() => data.value.purpose || '课堂示范')
const preview = computed(() => {
  const positions = new Set(selected.value)
  const hits = data.value.hits.filter((_, i) => positions.has(i))
  const keptKeys = new Set(hits.map(hitKey))
  const removed = data.value.confirmed.filter(hit => !keptKeys.has(hitKey(hit)))
  const added = hits.filter(hit => !confirmed(hit))
  const kept = hits.filter(confirmed)
  return { added, removed, kept }
})
// Rematching can drop old hits. Those removals matter on save, but aren't unsaved teacher edits.
const changed = computed(() => preview.value.added.length > 0
  || preview.value.removed.some(hit => candidateKeys.value.has(hitKey(hit)))
  || purpose.value !== originalPurpose.value)

async function canLeave() {
  if (busy.value || importing.value) return false
  if (!changed.value) return true
  return ElMessageBox.confirm('引用勾选或用途尚未保存，确定放弃修改？', '未保存的引用', {
    type: 'warning', autofocus: false, confirmButtonText: '放弃修改', cancelButtonText: '继续核对',
  }).then(() => true, () => false)
}
async function closeReview() {
  if (await canLeave()) emit('close')
}
onBeforeRouteLeave(canLeave)
watch(changed, (dirty, _, onCleanup) => {
  if (!dirty) return
  function preventDiscard(event: BeforeUnloadEvent) {
    event.preventDefault()
    event.returnValue = true
  }
  window.addEventListener('beforeunload', preventDiscard)
  onCleanup(() => window.removeEventListener('beforeunload', preventDiscard))
})

async function act(task: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try { await task() }
  catch (e) { error.value = errorMessage(e, '操作失败，请稍后重试') }
  finally { busy.value = false }
}
function viewOriginal() {
  if (format.value === 'download') return act(() => downloadMaterial(data.value.fileUrl, data.value.fileName))
  focus.value = undefined
  original.value = !original.value
}
function match() {
  if (!editable.value || changed.value) return
  return act(async () => {
    notice.value = ''
    // A successful match may have advanced the version. Retry only the read in that case.
    if (!pendingRead.value) {
      const result = await extractResourceKnowledge(data.value.id, props.courseId, data.value.version)
      pendingRead.value = JSON.parse(result.data.resultJson).source === 'SAVED' ? 'SAVED' : 'LOCAL'
    }
    data.value = (await edition(props.courseId, data.value.id)).data
    notice.value = pendingRead.value === 'SAVED'
      ? '已载入上传时的命中。完整字幕未保存，按新图谱匹配需附字幕上传新版。'
      : graphImported.value ? '图谱已导入。已重新匹配本版原文，请勾选要保留的引用。'
      : '已按当前图谱重新匹配，原有确认记录保持不变。'
    pendingRead.value = undefined
    graphImported.value = false
    emit('updated')
  })
}
async function graphSaved() {
  graphImported.value = true
  publishTeachingChange('graph')
  emit('graph')
  await match()
}
function resetSelection() {
  const item = data.value
  notice.value = ''
  error.value = ''
  selected.value = item.hits.flatMap((hit,i) => confirmed(hit) ? [i] : [])
  purpose.value = originalPurpose.value
  focus.value = undefined
  previewText.value = ''
  original.value = false
}
watch(data, resetSelection, { immediate: true, flush: 'sync' })

async function inspect(hit: Hit) {
  const id = data.value.id
  focus.value = hit
  original.value = format.value === 'pdf' || format.value === 'video'
  previewText.value = hit.context
  if (data.value.fileName.toLowerCase().endsWith('.pptx')) {
    try {
      const result = await getResourcePreview(id)
      if (data.value.id === id && focus.value?.number === hit.number) {
        previewText.value = result.data.slides?.find(s => s.number === hit.number)?.lines.join('\n') || hit.context
      }
    } catch { /* Archived slides retain a saved extract. */ }
  }
}
function show(id: number) {
  if (changed.value || pendingMatch.value) return
  return act(async () => { data.value = (await edition(props.courseId, id)).data })
}
function save() {
  if (!editable.value || pendingMatch.value) return
  return act(async () => {
    data.value = (await saveHits(props.courseId, data.value, selected.value, purpose.value)).data
    emit('updated')
    emit('close')
  })
}
</script>
<template>
  <el-dialog :model-value="true" title="资料版本与知识点" width="min(760px,95vw)" class="resource-dialog"
    :show-close="!busy && !importing" :close-on-press-escape="!busy && !importing" :close-on-click-modal="false" :before-close="closeReview">
    <div class="edition">
      <header>
        <b>V{{ data.revision }} · {{ data.fileName }}</b>
        <span v-if="!latest || readonly">只读</span>
        <span v-else-if="isDraft(data)">草稿 · 确认引用后仍仅教师可见</span>
        <el-button v-if="data.fileUrl" link type="primary" :disabled="busy" @click="viewOriginal">
          {{ format === 'download' ? '下载原文件' : original ? '收起原文件' : '查看原文件' }}
        </el-button>
        <el-button v-if="data.previousId" link type="primary" :disabled="busy || changed || pendingMatch" @click="show(data.previousId)">上一版</el-button>
        <el-button v-if="!latest" link :disabled="busy" @click="show(record.id)">返回所选版</el-button>
      </header>
      <p v-if="pendingMatch" role="status" class="change">
        <template v-if="graphImported">图谱已导入，无需重复构图。</template>
        {{ pendingRead ? (busy ? '正在读取匹配结果…' : '匹配已完成，结果尚未载入。') : (busy ? '正在匹配本版原文…' : '资料匹配未完成。') }}
      </p>
      <p v-if="error" role="alert" class="change">{{ error }}</p>
      <div v-for="(change,i) in data.changes" :key="i" class="change">
        <b>{{ change.old.name }} · {{ change.state }}</b>　原{{ change.old.location }}　{{ change.old.quote }}
        <div v-for="(part,j) in change.candidates" :key="j">{{ part.location }}　{{ part.text }}</div>
      </div>
      <div v-if="editable" class="review-tools">
        <el-button v-if="!pendingMatch && canBuildFrom(data)" type="primary" :disabled="changed || busy || importing" @click="importing = true">从本课件构图</el-button>
        <el-button :disabled="changed || busy || importing" @click="match">{{ pendingRead ? '重新读取匹配结果' : graphImported ? '仅重试资料匹配' : format === 'video' ? '重新载入视频匹配结果' : '重新匹配文档' }}</el-button>
        <el-button v-if="changed" link type="primary" :disabled="busy" @click="resetSelection">撤销修改</el-button>
      </div>
      <p v-if="notice" role="status">{{ notice }}</p>
      <template v-if="!pendingMatch">
        <slot v-if="editable" name="impact" :item="data" :positions="selected" />
        <div class="match-summary">
          <strong>推荐 {{ data.hits.length }} 处，已确认 {{ data.confirmed.length }} 处</strong>
          <span v-if="editable">保存后仅保留本次勾选的引用。</span>
          <p v-if="data.hits.length">同一知识点的相同摘录会合并，每个知识点最多推荐 4 处。<template v-if="format === 'video'">点时间回听原片，再勾选要保留的讲解。</template></p>
          <p v-if="editable && changed">保存或撤销修改后可切换版本与重新匹配。</p>
        </div>
        <details v-if="editable && (changed || preview.removed.length)" :open="!!preview.removed.length">
          <summary aria-live="polite">保存预览 · 新增 {{ preview.added.length }} 处，移除 {{ preview.removed.length }} 处，保留 {{ preview.kept.length }} 处</summary>
          <p v-if="purpose !== originalPurpose">引用用途从「{{ originalPurpose }}」改为「{{ purpose }}」。</p>
          <div v-for="c in preview.removed" :key="hitKey(c)" class="change">
            将移除 · {{ c.name }} · {{ c.location }}{{ candidateKeys.has(hitKey(c)) ? '' : '（原确认引用已不再命中）' }}
          </div>
          <div v-for="h in preview.added" :key="hitKey(h)">新增 · {{ h.name }} · {{ h.location }}</div>
          <div v-for="h in preview.kept" :key="hitKey(h)">保留 · {{ h.name }} · {{ h.location }}</div>
        </details>
        <template v-else-if="!editable">
          <div v-for="c in preview.removed" :key="hitKey(c)" class="change">原确认引用已不再命中。{{ c.name }} · {{ c.location }}</div>
        </template>
        <el-empty v-if="!data.hits.length" :description="editable && canBuildFrom(data) ? '未匹配到已有知识点。可从本课件构图，导入后将自动重新匹配。' : '没有命中已确认的知识点，可回到详情手工关联。视频需提供字幕或启用转写。'" :image-size="72"/>
        <div class="hits">
          <div v-for="{ hit: h, position: i } in reviewItems" :key="i" :class="{ selected: selected.includes(i) }">
            <el-checkbox v-model="selected" :value="i" :disabled="!editable || busy">{{ confirmed(h) ? '已确认' : '候选' }} · {{ h.name }}</el-checkbox>
            <el-button type="primary" link @click="inspect(h)">{{ h.location }} · {{ format === 'video' ? '定位原片' : '查看原文' }}</el-button>
            <div>{{ h.quote }}</div>
          </div>
        </div>
      </template>
      <p v-if="loading" role="status">正在获取原件…</p>
      <p v-if="previewError" role="alert" class="change">{{ previewError }}</p>
      <template v-if="url">
        <video v-if="format === 'video'" :key="focus?.number" controls :src="url + '#t=' + (focus?.second ?? 0)"
          :aria-label="focus ? '原片 ' + focus.location : data.fileName"
          @loadedmetadata="($event.target as HTMLVideoElement).scrollIntoView({ block: 'nearest' })" />
        <PdfCitation v-else-if="format === 'pdf' && focus" :url="url" :page="focus.number" />
        <object v-else-if="format === 'pdf'" type="application/pdf" aria-label="引用页" :data="url + '#page=1'" />
        <img v-else-if="format === 'image'" :src="url" :alt="data.fileName" />
        <iframe v-else-if="format === 'text'" sandbox="" title="原文" :src="url" />
      </template>
      <blockquote v-if="focus">{{ previewText }}</blockquote>
      <el-radio-group v-if="!pendingMatch && data.hits.length" v-model="purpose" aria-label="引用用途" :disabled="!editable || busy">
        <el-radio-button v-for="v in ['课堂示范','仅提及','补充解释','自主探索']" :key="v" :value="v">{{ v }}</el-radio-button>
      </el-radio-group>
    </div>
    <template #footer>
      <el-button :disabled="busy || importing" @click="closeReview">关闭</el-button>
      <el-button v-if="editable && !pendingMatch && (data.hits.length || data.confirmed.length)" type="primary" :loading="busy" @click="save">保存引用（{{ selected.length }}）</el-button>
    </template>
  </el-dialog>
  <GraphImportDialog v-if="importing" v-model="importing" :course-id="courseId" :source="data" @confirmed="graphSaved" />
</template>
<style scoped>
.edition { font-size: 14px; line-height: 1.7; overflow-wrap: anywhere; color: #394968 }
header { display: flex; gap: 6px 12px; align-items: center; flex-wrap: wrap; color: var(--ink); margin-bottom: 14px }
header b { font-size: 16px }
header span { color: #805210 }
.review-tools { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 12px; margin-bottom: 14px }
.review-tools :deep(.el-button), header :deep(.el-button) { margin: 0; min-height: 34px }
.match-summary { display: flex; align-items: baseline; flex-wrap: wrap; gap: 4px 14px; margin: 14px 0 12px; }
.match-summary strong { color: var(--ink); }
.match-summary p { flex-basis: 100%; margin: 0; color: var(--muted); font-size: 13px; }
.edition details { margin-bottom: 12px; }
.edition summary { cursor: pointer; padding: 6px 0; color: var(--blue-dark); }
.hits { max-height: 33vh; overflow: auto; margin-bottom: 14px }
.hits > div { border-top: 1px solid var(--line); padding: 10px 14px }
.hits .selected { background: var(--soft) }
.hits :deep(.el-checkbox) { height: auto; white-space: normal; margin-right: 12px }
.hits :deep(.el-checkbox__label) { line-height: 1.6 }
.hits :deep(.el-button) { white-space: normal; min-height: 34px; line-height: 1.45 }
.change, blockquote { padding: 10px 14px; border-radius: 8px; margin: 0 0 10px }
.change { background: #fff6e5; color: #874908 }
blockquote { white-space: pre-wrap; border-left: 3px solid var(--blue); background: var(--wash) }
video, iframe, object, img { display: block; width: 100%; height: min(38vh, 330px); border: 0; object-fit: contain; margin: 12px 0 }
@media (max-width: 540px) {
  .edition :deep(.el-radio-group) { display: grid; grid-template-columns: 1fr 1fr; gap: 8px }
  .edition :deep(.el-radio-button__inner) { width: 100%; padding: 11px 6px; font-size: 13px; border: 1px solid var(--el-border-color); border-radius: 7px; box-shadow: none }
}
</style>
