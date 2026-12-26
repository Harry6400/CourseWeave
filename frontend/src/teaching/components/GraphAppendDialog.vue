<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { relationLabels as labels } from './graphReview'
import { confirmKnowledgeGraph, generateKnowledgeGraphDraft, type GraphPreview } from '../api/knowledge'

const open = defineModel<boolean>({ required: true })
const props = defineProps<{ courseId: number; append?: boolean }>()
const emit = defineEmits<{ confirmed: [] }>()
const file = ref<File>()
const preview = ref<GraphPreview>()
const busy = ref(false)
const error = ref('')
const names = computed(() => new Map(preview.value?.draft.nodes.map(n => [n.code, n.name])))
const selected = ref<string[]>([])
const accepted = computed(() => new Set(selected.value))
const conflicts = computed(() => new Map(preview.value?.conflicts?.map(c => [c.code, c.reason])))
const keptEdges = computed(() => preview.value?.draft.edges.filter(
  edge => accepted.value.has(edge.sourceCode) && accepted.value.has(edge.targetCode),
) ?? [])
const available = computed(() => preview.value?.draft.nodes
  .filter(node => !conflicts.value.has(node.code)).map(node => node.code) ?? [])
function clear() {
  selected.value = []
  file.value = undefined
  preview.value = undefined
  error.value = ''
}
watch(() => props.courseId, () => { open.value = false })
function selectFile(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
  error.value = (file.value?.size ?? 0) > 20 * 1024 * 1024 ? '材料超过 20 MB，请拆分后上传。' : ''
  if (error.value) file.value = undefined
}
async function submit() {
  const course = props.courseId
  if (!open.value || busy.value || !file.value || !course || (preview.value && !selected.value.length)) return
  busy.value = true
  error.value = ''
  try {
    if (!preview.value) {
      const response = await generateKnowledgeGraphDraft(course, file.value, props.append)
      if (course === props.courseId && open.value) {
        preview.value = response.data
        selected.value = [...available.value]
      }
    } else {
      await confirmKnowledgeGraph(preview.value.id, course, [...selected.value])
      if (course !== props.courseId || !open.value) return
      open.value = false
      emit('confirmed')
    }
  } catch (e: unknown) {
    const cause = e as { response?: { data?: { message?: string } }, message?: string }
    error.value = cause.response?.data?.message || cause.message || '操作失败，请刷新图谱后检查结果。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog v-model="open" :title="preview ? '核对知识点与原文' : append ? '从课程材料追加知识点' : '从课程材料生成图谱'"
    width="min(660px, 94vw)" destroy-on-close :show-close="!busy" :close-on-click-modal="false"
    :close-on-press-escape="!busy" @closed="clear">
    <section class="import-panel">
      <template v-if="!preview">
        <label for="material">选择一份课程材料</label>
        <input data-teaching-field id="material" type="file" accept=".pptx,.docx,.pdf,.txt,.md" :disabled="busy" @change="selectFile">
        <p>支持 PPTX、文字版 PDF、DOCX 和 UTF-8 文本（TXT、MD）。单份不超过 20 MB。</p>
        <p>生成时会将课程名称和材料正文发送给已配置的模型。请使用可共享的材料，移除个人信息。确认导入前不会修改图谱。</p>
        <p v-if="append">保留已有知识点和关系。同名候选会标出，确认前可逐项取舍。</p>
      </template>
      <template v-else>
        <strong>{{ file?.name }}</strong>
        <p>保留能从原文核实的知识点。取消上级后，所选下级将独立导入。仅保留两端均选中的关系，导入后可编辑。预览有效期 15 分钟。</p>
        <div class="summary">
          <span aria-live="polite">已选 {{ selected.length }} / {{ preview.draft.nodes.length }} 个知识点</span>
          <el-button link type="primary" :disabled="busy || !available.length" @click="selected = selected.length === available.length ? [] : [...available]">
            {{ selected.length === available.length ? '清空选择' : '全选可导入项' }}
          </el-button>
        </div>
        <div class="review" tabindex="0" aria-label="候选知识点和关系">
          <article v-for="node in preview.draft.nodes" :key="node.code" :class="{ skipped: !accepted.has(node.code) }">
            <label class="pick">
              <input data-teaching-field v-model="selected" type="checkbox" :value="node.code" :disabled="busy || conflicts.has(node.code)">
              <strong>{{ node.name }}</strong>
            </label>
            <small>{{ node.code }} · {{ node.difficulty }}
              <template v-if="node.parentCode"> · {{ accepted.has(node.parentCode) ? '上级 ' + names.get(node.parentCode) : '上级未选' }}</template>
            </small>
            <p v-if="conflicts.has(node.code)" class="conflict">{{ conflicts.get(node.code) }}</p>
            <p v-if="node.description">{{ node.description }}</p>
            <blockquote>{{ node.location }}　{{ node.quote }}</blockquote>
          </article>
          <strong v-if="keptEdges.length">所选节点之间的候选关系</strong>
          <p v-for="(edge, i) in keptEdges" :key="i">
            {{ names.get(edge.sourceCode) }} <b>{{ labels[edge.relationType] }}</b> {{ names.get(edge.targetCode) }}
          </p>
        </div>
      </template>
      <el-alert v-if="error" type="error" :closable="false" :title="error" show-icon />
    </section>
    <template #footer>
      <el-button :disabled="busy" @click="open = false">取消</el-button>
      <el-button v-if="preview" :disabled="busy" @click="clear">重新选择</el-button>
      <el-button type="primary" :disabled="!file || !courseId || (!!preview && !selected.length)" :loading="busy" @click="submit">
        {{ preview ? '确认导入 ' + selected.length + ' 项' : '确认发送给模型并预览' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.import-panel { display: grid; gap: 12px; color: var(--muted); line-height: 1.65; overflow-wrap: anywhere; }
.import-panel > * { min-width: 0; }
label, strong { color: var(--ink); font-weight: 600; }
input[type=file] { padding: 18px; border-radius: 8px; border: 1px dashed #849fdf; background: var(--wash); }
.summary, .pick { display: flex; align-items: center; gap: 10px; }
.summary { flex-wrap: wrap; justify-content: space-between; color: var(--blue); }
.pick input { flex-shrink: 0; width: 17px; height: 17px; margin: 0; accent-color: var(--blue); }
.conflict { color: #92400e; }
.skipped blockquote { background: var(--wash); border-color: #ced9ed; color: var(--muted); }
.skipped strong, small { color: var(--muted); }
input::file-selector-button { border: 1px solid #b8ccf5; color: var(--blue); background: white; border-radius: 6px; padding: 7px 12px; margin-right: 12px; cursor: pointer; }
p { margin: 0; }
.review { max-height: 45vh; overflow: auto; padding-right: 8px; }
article { border-top: 1px solid var(--line); padding: 12px 0; }
blockquote { margin: 6px 0 0; padding: 6px 12px; background: var(--soft); border-left: 3px solid #486fd0; color: var(--blue); }
b { color: var(--blue); padding: 0 5px; }
</style>
