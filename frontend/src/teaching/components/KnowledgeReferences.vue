<script setup lang="ts">
import { computed, ref } from 'vue'
import type { TeacherCourse } from '../api/knowledge'
import {
  confirmReference, getReference, listReferences, validateReference,
  type Selection, type Receipt, type Summary, type ReferenceRequest,
} from '../api/references'

const props = defineProps<{
  course: TeacherCourse
  version: number
  nodes: { rawId: number; name: string; code: string }[]
  initialId?: number
}>()
const emit = defineEmits<{ close: []; refresh: [] }>()
const available = computed(() => props.course.classes.filter(c => c.status === 'OPEN'))
const classId = ref(available.value.length === 1 ? available.value[0]?.id : undefined)
const nodeIds = ref<number[]>(props.initialId ? [props.initialId] : [])
const busy = ref(false)
const error = ref('')
const preview = ref<Selection>()
const pending = ref<ReferenceRequest>()
const receipt = ref<Receipt>()
const history = ref<Summary[]>([])
const hasMore = ref(false)
const page = ref<'select' | 'review' | 'history' | 'saved'>('select')
const shown = computed(() => page.value === 'saved' ? receipt.value?.selection : preview.value)
const date = (value: string) => value.slice(0, 16).replace('T', ' ')

async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '操作失败，请重试'
  } finally {
    busy.value = false
  }
}

function review() {
  if (classId.value == null || !nodeIds.value.length) return
  const body = {
    courseId: props.course.id, graphVersion: props.version, classId: classId.value,
    knowledgeNodeIds: [...nodeIds.value],
  }
  void run(async () => {
    preview.value = (await validateReference(body)).data
    pending.value = body
    page.value = 'review'
  })
}

function save() {
  const body = pending.value
  if (!body) return
  void run(async () => {
    receipt.value = (await confirmReference(body)).data
    page.value = 'saved'
  })
}

function browse(more = false) {
  void run(async () => {
    const before = more ? history.value.at(-1)?.id : undefined
    const rows = (await listReferences(props.course.id, before)).data
    history.value = more ? history.value.concat(rows) : rows
    hasMore.value = rows.length === 20
    page.value = 'history'
  })
}

function inspect(id: number) {
  void run(async () => {
    receipt.value = (await getReference(props.course.id, id)).data
    page.value = 'saved'
  })
}

function choose() {
  page.value = 'select'
  error.value = ''
}
</script>

<template>
  <el-dialog :model-value="true" width="min(620px, 94vw)" title="知识点引用"
    :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" @close="emit('close')">
    <div class="references" v-loading="busy">
      <div class="course"><strong>{{ course.courseName }}</strong><span>当前图谱 V{{ version }}</span></div>
      <template v-if="page === 'select'">
        <p v-if="!available.length || !nodes.length">需要开放的教学班和已确认的知识点才能创建引用。已有记录仍可查阅。</p>
        <el-form v-else label-position="top">
          <el-form-item label="教学班">
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="classId" placeholder="选择本课教学班" :disabled="busy">
              <el-option v-for="c in available" :key="c.id" :value="c.id" :label="c.className + ' · #' + c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="知识点">
            <el-select popper-class="teaching-options" :show-arrow="false" v-model="nodeIds" filterable multiple :multiple-limit="100" :disabled="busy" placeholder="搜索名称或编码，可多选">
              <el-option v-for="n in nodes" :key="n.rawId" :value="n.rawId" :label="n.name + ' · ' + n.code" />
            </el-select>
          </el-form-item>
        </el-form>
        <p>核对后可保存知识点和材料原文，供日后查阅。此操作不会发布任务。</p>
      </template>
      <template v-else-if="page === 'history'">
        <p v-if="!history.length">本课程还没有保存过引用。</p>
        <div class="scroll">
          <button v-for="row in history" :key="row.id" type="button" class="record" @click="inspect(row.id)">
            <strong>#{{ row.id }} · {{ row.className }}</strong>
            <span>V{{ row.graphVersion }} · {{ row.nodeCount }} 个知识点</span>
            <time>{{ date(row.createdAt) }}</time>
          </button>
          <el-button v-if="hasMore" link type="primary" @click="browse(true)">加载更多</el-button>
        </div>
      </template>
      <template v-else-if="shown">
        <div class="summary">
          <b v-if="page === 'saved' && receipt">已保存 #{{ receipt.id }} · {{ date(receipt.createdAt) }}</b>
          <b v-else>待确认</b>
          <span>{{ shown.className }} · 图谱 V{{ shown.graphVersion }} · {{ shown.nodes.length }} 个知识点</span>
        </div>
        <p v-if="version !== shown.graphVersion">这份记录保留了旧版内容。再次使用前，请按当前图谱重新核对。</p>
        <div class="scroll">
          <article v-for="node in shown.nodes" :key="node.id">
            <strong>{{ node.nodeName }}</strong> <small>{{ node.nodeCode || 'KN-' + node.id }}</small>
            <p v-if="node.description">{{ node.description }}</p>
            <blockquote v-if="node.sourceQuote">{{ node.sourceLocation }} · {{ node.sourceQuote }}</blockquote>
            <small v-else>暂无材料原文</small>
          </article>
        </div>
      </template>
      <div v-if="error" role="alert">
        {{ error }} <el-button link type="primary" @click="emit('refresh')">关闭并刷新图谱</el-button>
      </div>
    </div>
    <template #footer>
      <el-button v-if="page !== 'history'" :disabled="busy" @click="browse()">引用记录</el-button>
      <el-button v-if="page !== 'select'" :disabled="busy" @click="choose">{{ page === 'review' ? '返回修改' : '重新选择' }}</el-button>
      <el-button v-if="page === 'select'" type="primary" :disabled="busy || classId == null || !nodeIds.length" @click="review">核对引用</el-button>
      <el-button v-if="page === 'review'" type="primary" :disabled="busy" @click="save">确认保存</el-button>
      <el-button v-if="page === 'saved'" type="primary" @click="emit('close')">完成</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.references { color: #394968; overflow-wrap: anywhere; line-height: 1.6; }
.course, .summary, .record { display: flex; flex-wrap: wrap; align-items: center; gap: 5px 14px; justify-content: space-between; }
.course { margin-bottom: 16px; color: var(--ink); }
.course span, .summary b { border-radius: 5px; padding: 3px 9px; color: var(--blue); background: var(--soft); }
.scroll { max-height: 42vh; overflow-y: auto; margin-top: 12px; }
article, .record { padding: 12px 6px; border-top: 1px solid var(--line); }
.record { width: 100%; background: white; border: 0; border-bottom: 1px solid var(--line); color: inherit; cursor: pointer; font: inherit; }
.record:hover { background: var(--soft); }
small, time, p { color: var(--muted); font-size: 13px; }
article > small:last-child { display: block; }
blockquote { margin: 8px 0 0; padding: 8px 12px; background: var(--wash); border-left: 3px solid #486fd0; }
[role=alert] { margin-top: 12px; color: #b3261e; }
</style>
