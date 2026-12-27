<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import {
  confirmKnowledgeGraph,
  extractLocalGraph,
  getKnowledgeGraph,
  type GraphPreview,
  type GraphSelection,
} from '../api/knowledge'
import GraphAppendDialog from './GraphAppendDialog.vue'
import GraphPreviewReview from './GraphPreviewReview.vue'
import GraphJobStatus from './GraphJobStatus.vue'
import { useGraphJob } from './useGraphJob'
import GraphMaterialSource from './GraphMaterialSource.vue'
import { initialSelection, importCounts } from './graphReview'
import type { Edition } from '../api/editions'
import { checkSource, previewEdition } from '../resource/editionGraph'
import { errorMessage } from '../resource/materialSource'

const open = defineModel<boolean>({ required: true })
const props = withDefaults(defineProps<{ courseId: number; guidance?: string; source?: Edition; append?: boolean; reviewedFile?: File }>(), {
  append: undefined,
})
const emit = defineEmits<{ confirmed: [] }>()
const file = ref<File | undefined>(props.reviewedFile)
const mode = ref<'local' | 'model'>('local')
const consent = ref(false)
const prepared = ref<{ name: string; guidance?: string }>()
const preview = ref<GraphPreview>()
const busy = ref(false)
const error = ref('')
const recovery = ref<'verify' | 'blocked' | 'confirmed'>()
let versionCheck: AbortController | undefined
onBeforeUnmount(() => {
  versionCheck?.abort()
  preview.value = undefined
})
const selection = ref<GraphSelection>({ nodeCodes: [], edgeIndexes: [] })
const counts = computed(() => preview.value && importCounts(preview.value, selection.value))
function show(result: GraphPreview) {
  recovery.value = undefined
  error.value = ''
  preview.value = result
  selection.value = initialSelection(result)
}
const { job, issue, pending, reset, run } = useGraphJob(() => props.courseId, show)
const locked = computed(() => busy.value || pending.value)
const ready = computed(() => {
  if (!open.value || !props.courseId || locked.value || recovery.value) return false
  if (counts.value) return counts.value.newNodes + counts.value.newEdges > 0
  if (job.value) return job.value.phase === 'READY' && !!prepared.value && consent.value && !issue.value
  return !!file.value || !!props.source
})

watch(mode, (chosen) => {
  consent.value = false
  reset()
  prepared.value = undefined
  if (chosen === 'model' && open.value) void run('current')
})
watch(
  open,
  (visible) => {
    if (visible && props.reviewedFile) file.value = props.reviewedFile
    if (!visible) {
      versionCheck?.abort()
      reset()
    }
  },
  { flush: 'sync' },
)
const deadline = computed(() =>
  preview.value?.expiresAt
    ? new Date(preview.value.expiresAt).toLocaleTimeString('zh-CN', {
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
      })
    : '',
)
watch([file, mode], () => {
  error.value = ''
})
function clear() {
  reset()
  recovery.value = undefined
  prepared.value = undefined
  mode.value = 'local'
  consent.value = false
  file.value = undefined
  preview.value = undefined
  selection.value = { nodeCodes: [], edgeIndexes: [] }
  error.value = ''
}
watch(
  () => props.courseId,
  () => {
    versionCheck?.abort()
    clear()
    open.value = false
  },
)
async function abandon() {
  if (job.value) {
    await run('cancel')
    if (issue.value) return
  }
  clear()
}

// A revision change alone cannot identify which teacher or request wrote the graph.
async function verifyVersion(reason = '') {
  const course = props.courseId
  const draft = preview.value
  if (!draft || !open.value || versionCheck) return
  const controller = new AbortController()
  versionCheck = controller
  busy.value = true
  recovery.value = 'verify'
  error.value = '正在核对本课图谱版本，请勿重复导入。'
  try {
    const { data } = await getKnowledgeGraph(course, controller.signal)
    if (controller.signal.aborted || course !== props.courseId || draft !== preview.value) return
    if (data?.courseId !== course || !Number.isSafeInteger(data.graphVersion) || data.graphVersion < 0)
      throw Error('无法核对本课图谱版本')
    const current = data.graphVersion
    if (!Number.isSafeInteger(draft.graphVersion) || draft.graphVersion < 0) {
      recovery.value = 'blocked'
      error.value = `本课图谱当前为 V${current}。预览缺少有效版本，无法确认本次导入是否成功。请先对照图谱。`
    } else if (current !== draft.graphVersion) {
      recovery.value = 'blocked'
      error.value = `本课图谱当前为 V${current}，无法确认本次导入是否成功。请对照图谱，仍需补充时重新生成预览。`
    } else if (Date.parse(draft.expiresAt) <= Date.now()) {
      recovery.value = 'blocked'
      error.value = '预览已到期，请核对图谱后重新生成预览。'
    } else {
      recovery.value = undefined
      error.value = `${reason ? reason + ' ' : ''}本课图谱仍为 V${current}。请核对勾选，再决定是否重试。`
    }
  } catch {
    if (!controller.signal.aborted && course === props.courseId && draft === preview.value)
      error.value = '暂时无法核对本课图谱。已保留预览和勾选，请重新核对版本。'
  } finally {
    versionCheck = undefined
    busy.value = false
  }
}

async function submit() {
  const course = props.courseId
  if (!ready.value) return
  if (!preview.value && mode.value === 'model') {
    if (job.value) {
      consent.value = false
      await run('start')
    } else if (file.value) {
      prepared.value = { name: file.value.name, guidance: props.guidance }
      await run('prepare', file.value, prepared.value.guidance)
    }
    return
  }
  busy.value = true
  error.value = ''
  try {
    if (!preview.value) {
      const source = props.source
      const result = source
        ? await previewEdition(course, source)
        : (await extractLocalGraph(course, file.value!)).data
      if (course === props.courseId && open.value && source === props.source) show(result)
    } else {
      const draft = preview.value
      const source = props.source
      if (source) {
        await checkSource(course, source)
        if (course !== props.courseId || !open.value || draft !== preview.value || source !== props.source) return
      }
      try {
        await confirmKnowledgeGraph(draft.id, course, selection.value)
      } catch (cause) {
        if (course !== props.courseId || !open.value || draft !== preview.value) return
        const message = (cause as { response?: { data?: { message?: string } } })?.response?.data?.message
          || (cause instanceof Error && !('request' in cause) ? cause.message : '')
        if (/预览已(失效|过期)/.test(message)) {
          recovery.value = 'blocked'
          error.value = message + '。请先对照本课图谱，避免重复导入。'
        } else {
          await verifyVersion(message)
        }
        return
      }
      if (course !== props.courseId || !open.value || draft !== preview.value) return
      recovery.value = 'confirmed'
      open.value = false
      emit('confirmed')
    }
  } catch (e: unknown) {
    error.value = errorMessage(e, '操作失败，请刷新图谱后检查结果。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <GraphAppendDialog v-if="append != null && !source" v-model="open" :course-id="courseId" :append="append" @confirmed="emit('confirmed')" />
  <el-dialog
    v-else
    v-model="open"
    :append-to-body="!!source"
    :title="preview ? '核对知识点与关系' : '从课程材料生成图谱'"
    :width="preview ? 'min(880px, 94vw)' : 'min(660px, 94vw)'"
    :top="preview ? '4vh' : '6vh'"
    destroy-on-close
    :show-close="!locked"
    :close-on-click-modal="false"
    :close-on-press-escape="!locked"
    @closed="clear"
  >
    <section class="import-panel">
      <GraphJobStatus
        v-if="job && !preview"
        :job="job"
        :filename="prepared?.name"
        :guidance="prepared?.guidance"
        v-model="consent"
      />
      <div v-else-if="source && !preview">
        <strong>{{ source.fileName }} · V{{ source.revision }}</strong>
        <p>使用已上传原件在本机提取，不执行代码或调用模型。确认导入后将重新匹配这份资料的引文，仍需单独核对保存。</p>
      </div>
      <GraphMaterialSource
        v-else-if="!preview"
        v-model="file"
        v-model:mode="mode"
        :busy="locked"
        :guidance="guidance"
      />
      <template v-else>
        <p class="meta">
          <b>{{ preview.localReview ? '本地提取' : 'AI 构图' }}</b>
          <strong v-if="!job || prepared" :title="source?.fileName || file?.name">{{ source?.fileName || file?.name }}</strong>
          <span v-if="preview.graphVersion != null">图谱 V{{ preview.graphVersion }}</span>
          <span>{{ deadline ? '预览截至 ' + deadline : '预览有效期 15 分钟' }}</span>
        </p>
        <p v-if="preview.localReview?.excluded || preview.omittedSuggestions" class="omissions">
          <span v-if="preview.localReview?.excluded"
            >已跳过 {{ preview.localReview.excluded }} 处疑似敏感命中。</span
          >
          <span v-if="preview.omittedSuggestions"
            >已有路径方向不同，已跳过 {{ preview.omittedSuggestions }} 条先修建议。</span
          >
        </p>
        <GraphPreviewReview v-model="selection" :preview="preview" :busy="busy" />
      </template>
      <el-alert v-if="issue || error" :type="recovery === 'verify' && busy ? 'info' : 'error'"
                :closable="false" :title="issue || error" show-icon />
      <div v-if="recovery === 'verify' || recovery === 'blocked'">
        <a :href="'/teacher/knowledge-graph?courseId=' + courseId" target="_blank" rel="noopener">
          在新标签页核对本课图谱
        </a>
        <el-button v-if="recovery === 'verify'" text :disabled="locked" @click="verifyVersion()">
          重新核对版本
        </el-button>
      </div>
    </section>
    <template #footer>
      <div class="actions">
        <div v-if="counts" class="summary" aria-live="polite">
          <strong v-if="counts.newNodes + counts.newEdges">新增 {{ counts.newNodes }} 个知识点 · {{ counts.newEdges }} 条关系</strong>
          <strong v-else>请选择至少一项新增内容</strong>
          <span>复用 {{ counts.reusedNodes }} 个知识点 · {{ counts.reusedEdges }} 条关系</span>
        </div>
        <div>
          <el-button :disabled="locked" @click="open = false">
            {{ job?.phase === 'RUNNING' ? '后台继续' : job?.phase === 'COMPLETE' ? '稍后核对' : '关闭' }}
          </el-button>
          <el-button v-if="!source && (preview || job)" :disabled="locked" @click="abandon">
            {{
              job?.phase === 'RUNNING' ? '停止后续批次' : job?.phase === 'COMPLETE' ? '丢弃预览' : '更换材料'
            }}
          </el-button>
          <el-button v-if="issue && job" :loading="pending" @click="run('poll')">刷新进度</el-button>
          <el-button
            v-else-if="!job || job.phase === 'READY' || preview"
            type="primary"
            :disabled="!ready"
            :loading="locked"
            @click="submit"
          >
            {{ preview ? '确认导入' : job ? '确认发送并构图' : mode === 'model' ? '预检材料' : '生成预览' }}
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.import-panel {
  display: grid;
  gap: 12px;
  color: var(--muted);
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.import-panel > * {
  min-width: 0;
}
strong {
  color: var(--ink);
  font-weight: 600;
}
.meta b {
  color: var(--blue);
  background: var(--soft);
  padding: 1px 7px;
  border-radius: 4px;
}
.omissions {
  color: #865800;
  font-size: 13px;
  padding: 4px 10px;
  background: #fff7e6;
  border-radius: 5px;
}
p {
  margin: 0;
}
.meta,
.actions {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
  color: var(--muted);
  font-size: 13px;
}
.meta strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 55%;
}
.summary {
  display: grid;
  gap: 3px;
  text-align: left;
}
.summary strong {
  color: var(--blue);
  font-size: 14px;
}
.actions > div:last-child {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: flex-end;
  margin-left: auto;
}
.actions .el-button + .el-button {
  margin-left: 0;
}
.actions .el-button--primary {
  --el-button-disabled-bg-color: #486fd0;
  --el-button-disabled-border-color: #486fd0;
  --el-button-bg-color: var(--blue);
  --el-button-border-color: var(--blue);
  --el-button-hover-bg-color: var(--blue);
  --el-button-hover-border-color: var(--blue);
}
@media (max-width: 450px) {
  .actions .el-button {
    padding-inline: 10px;
  }
  .meta strong {
    max-width: 100%;
  }
}
</style>
