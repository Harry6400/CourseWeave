<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { confirmKnowledgeGraph, generateKnowledgeGraphDraft, type GraphPreview } from '../../api/knowledge'

const open = defineModel<boolean>({ required: true })
const props = defineProps<{ courseId: number }>()
const emit = defineEmits<{ confirmed: [] }>()
const file = ref<File>()
const preview = ref<GraphPreview>()
const busy = ref(false)
const error = ref('')
const labels = { CONTAINS: '包含', PREREQUISITE: '先于', RELATED: '关联' }
const names = computed(() => new Map(preview.value?.draft.nodes.map(n => [n.code, n.name])))
function clear() {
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
  if (busy.value || !file.value || !course) return
  busy.value = true
  error.value = ''
  try {
    if (!preview.value) {
      const response = await generateKnowledgeGraphDraft(course, file.value)
      if (course === props.courseId && open.value) preview.value = response.data
    } else {
      await confirmKnowledgeGraph(preview.value.id, course)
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
  <el-dialog v-model="open" :title="preview ? '核对知识点与原文' : '从课程材料生成图谱'"
    width="min(660px, 94vw)" destroy-on-close :show-close="!busy" :close-on-click-modal="false"
    :close-on-press-escape="!busy" @closed="clear">
    <section class="import-panel">
      <template v-if="!preview">
        <label for="material">选择一份课程材料</label>
        <input id="material" type="file" accept=".pptx,.docx,.pdf,.txt,.md" :disabled="busy" @change="selectFile">
        <p>支持 PPTX、文字版 PDF、DOCX 和 UTF-8 文本（TXT、MD）。单份不超过 20 MB，正文含定位标记最多 24,000 字符。</p>
        <p>生成时会将课程名称和材料正文发送给已配置的模型。请使用可共享的材料，移除个人信息。确认导入前不会修改图谱。</p>
      </template>
      <template v-else>
        <strong>{{ file?.name }} · {{ preview.draft.nodes.length }} 个知识点 · {{ preview.draft.edges.length }} 条关系</strong>
        <p>请核对每条引用能否支持对应的知识点。预览有效期 15 分钟，确认后可手动编辑。</p>
        <div class="review" tabindex="0" aria-label="候选知识点和关系">
          <article v-for="node in preview.draft.nodes" :key="node.code">
            <strong>{{ node.name }}</strong> · {{ node.difficulty }}
            <span v-if="node.parentCode"> · 上级 {{ names.get(node.parentCode) }}</span>
            <p v-if="node.description">{{ node.description }}</p>
            <blockquote>{{ node.location }}　{{ node.quote }}</blockquote>
          </article>
          <p v-for="(edge, i) in preview.draft.edges" :key="i">
            {{ names.get(edge.sourceCode) }} <b>{{ labels[edge.relationType] }}</b> {{ names.get(edge.targetCode) }}
          </p>
        </div>
      </template>
      <el-alert v-if="error" type="error" :closable="false" :title="error" show-icon />
    </section>
    <template #footer>
      <el-button :disabled="busy" @click="open = false">取消</el-button>
      <el-button v-if="preview" :disabled="busy" @click="clear">重新选择</el-button>
      <el-button type="primary" :disabled="!file || !courseId" :loading="busy" @click="submit">
        {{ preview ? '确认导入' : '生成预览' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.import-panel { display: grid; gap: 12px; color: #475569; line-height: 1.65; overflow-wrap: anywhere; }
.import-panel > * { min-width: 0; }
label, strong { color: #14213d; font-weight: 600; }
input { padding: 18px; border-radius: 8px; border: 1px dashed #82b9af; background: #f6fcfb; }
input::file-selector-button { border: 1px solid #b0dcd5; color: #12645d; background: white; border-radius: 6px; padding: 7px 12px; margin-right: 12px; cursor: pointer; }
p { margin: 0; }
.review { max-height: 45vh; overflow: auto; padding-right: 8px; }
article { border-top: 1px solid #e4eaf0; padding: 12px 0; }
blockquote { margin: 6px 0 0; padding: 6px 12px; background: #f2faf8; border-left: 3px solid #49b5a8; color: #17675f; }
b { color: #17675f; padding: 0 5px; }
</style>
