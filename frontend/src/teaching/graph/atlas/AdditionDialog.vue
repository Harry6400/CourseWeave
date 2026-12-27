<script setup lang="ts">
import { computed, onUnmounted, ref, shallowRef } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, ArrowRight, CircleCheck } from '@element-plus/icons-vue'
import { missingConcepts } from './missingConcepts'
import { nodeSummary } from './units'
import type { KnowledgeGraphData } from '../../api/knowledge'
import {
  referenceCourse,
  previewAdditions,
  confirmAdditions,
  type AdditionPreview,
  type TemplateItem,
} from '../../api/graphAdditions'
import { relations } from '../topology'

const props = defineProps<{ courseId: number; version: number; selected?: number }>()
const emit = defineEmits<{ close: []; saved: [id?: number] }>()
const selection = ref<string[]>([])
const catalog = shallowRef<TemplateItem[]>([])
const reference = shallowRef<KnowledgeGraphData>()
const suggestions = computed(() =>
  reference.value ? missingConcepts(catalog.value, reference.value, props.selected) : [],
)
const suggested = ref(false)
const reasons = computed(
  () =>
    new Map(
      suggestions.value.map((row) => [
        row.item.code,
        '模板先修 · ' +
          [...row.targets].slice(0, 2).join('、') +
          (row.targets.size > 2 ? ' 等 ' + row.targets.size + ' 点' : ''),
      ]),
    ),
)
const plan = shallowRef<AdditionPreview>()
const error = ref('')
const loading = ref(false)
const saving = ref(false)
const filter = ref('')
const group = ref('')
const available = computed(() => catalog.value.filter((t) => t.status === 'MISSING'))
const byCode = computed(() => new Map(catalog.value.map((t) => [t.code, t])))
const units = computed(() => catalog.value.filter((t) => !t.parentCode))
const addedSummary = computed(() => {
  const codes = new Set(plan.value?.addedCodes)
  return nodeSummary(codes.size, units.value.filter(u => codes.has(u.code)).length)
})
const aiCodes = computed(() => available.value
  .filter(t => ['PU13', 'PU14'].includes(t.parentCode || t.code))
  .map(t => t.code))
function selectAi() {
  selection.value = [...new Set([...selection.value, ...aiCodes.value])]
}
const visible = computed(() => {
  const q = filter.value.trim().toLowerCase()
  const options = suggested.value ? suggestions.value.map((row) => row.item) : catalog.value
  return options.filter(
    (t) =>
      (!group.value || group.value === (t.parentCode || t.code)) &&
      [t.code, t.name, t.description].some((v) => v?.toLowerCase().includes(q)),
  )
})
const selectable = computed(() => visible.value.filter((t) => t.status === 'MISSING'))
const all = computed(
  () => selectable.value.length > 0 && selectable.value.every((t) => selection.value.includes(t.code)),
)
function toggleSuggestions() {
  suggested.value = !suggested.value
  group.value = ''
  filter.value = ''
}
function toggleVisible() {
  const selected = new Set(selection.value)
  for (const t of selectable.value) {
    if (all.value) selected.delete(t.code)
    else selected.add(t.code)
  }
  selection.value = [...selected]
}
function name(code: string) {
  return byCode.value.get(code)?.name ?? code
}
let request: AbortController | undefined
const payload = () => ({
  courseId: props.courseId,
  expectedVersion: props.version,
  codes: [...selection.value],
})
async function review(initial = false) {
  if (loading.value || saving.value) return
  const controller = new AbortController()
  request?.abort()
  request = controller
  error.value = ''
  loading.value = true
  try {
    const { data } = await previewAdditions(payload(), controller.signal)
    if (controller.signal.aborted) return
    if (data.courseId !== props.courseId || data.graphVersion !== props.version || !data.fingerprint)
      throw Error('图谱版本已变化，请关闭并刷新图谱。')
    catalog.value = data.items
    if (!initial) plan.value = data
    else if (available.value.length) {
      const match = await referenceCourse(props.courseId, controller.signal).catch(() => null)
      if (
        !controller.signal.aborted &&
        match?.data.courseId === props.courseId &&
        match.data.graphVersion === props.version &&
        Array.isArray(match.data.edges) &&
        Array.isArray(match.data.nodes)
      )
        reference.value = match.data
    }
  } catch (e) {
    if (!controller.signal.aborted)
      error.value = e instanceof Error ? e.message : '暂时无法核对，请重新加载。'
  } finally {
    if (!controller.signal.aborted) loading.value = false
  }
}
async function save() {
  if (!plan.value?.addedCodes.length || saving.value) return
  saving.value = true
  const batch = payload()
  try {
    const { data } = await confirmAdditions(batch, plan.value.fingerprint)
    ElMessage.success('已补齐 ' + addedSummary.value + ' 和 ' + data.addedEdges + ' 条关系')
    emit('saved', data.nodeIds[batch.codes[0]])
  } catch (e) {
    plan.value = undefined
    error.value = (e instanceof Error ? e.message : '无法确认写入结果。') + ' 请刷新图谱后重新核对。'
  } finally {
    saving.value = false
  }
}
void review(true)
onUnmounted(() => request?.abort())
</script>
<template>
  <el-dialog
    :model-value="true"
    title="补齐 Python 图谱"
    width="min(780px,96vw)"
    top="5vh"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @close="emit('close')"
  >
    <section class="addition">
      <p class="intro">
        对照全课模板核对 V{{ version }}，只新增所选知识点及必要的上级。保留已有名称、引文、层级和连线。
      </p>
      <p v-if="error" role="alert">
        {{ error }}
        <el-button v-if="!catalog.length" link @click="review(true)">重新加载</el-button>
      </p>
      <template v-if="!plan">
        <div class="recommend" v-if="suggestions.length">
          <div>
            <b>发现 {{ suggestions.length }} 个可选先修点</b>
            <small>按模板先修链查找。优先当前点和能衔接多个内容的概念，实际教学顺序由你核对。</small>
          </div>
          <button type="button" :aria-pressed="suggested" @click="toggleSuggestions">
            {{ suggested ? '查看全部' : '只看建议' }}
          </button>
        </div>
        <p v-if="!loading && !error && catalog.length && !available.length">
          没有可直接补入的知识点。仍可从材料提取或手动新增。
        </p>
        <div class="filters">
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="group" aria-label="按单元查看">
            <el-option value="" label="全部单元" />
            <el-option v-for="u in units" :key="u.code" :value="u.code" :label="u.name" />
          </el-select>
          <el-input
            v-model="filter"
            aria-label="查找模板知识点"
            placeholder="搜索概念、编码或说明"
            clearable
            :prefix-icon="Search"
          />
        </div>
        <div class="count">
          <b>可补齐 {{ available.length }}</b>
          <span>已有 {{ catalog.filter((t) => t.status === 'EXISTING').length }}</span>
          <span>需核对 {{ catalog.filter((t) => t.status === 'CONFLICT').length }}</span>
          <el-button v-if="aiCodes.length" link type="primary" @click="selectAi"
            :disabled="loading || aiCodes.every(code => selection.includes(code))">
            选中 AI 专题（{{ aiCodes.length }}）
          </el-button>
          <el-button link type="primary" :disabled="!selectable.length || loading" @click="toggleVisible">
            {{ all ? '取消当前结果' : '选中当前结果' }}
          </el-button>
        </div>
        <div class="rows" v-loading="loading" :inert="loading">
          <p v-if="!visible.length && !loading && !error">没有匹配的概念，请换个词试试。</p>
          <label
            v-for="t in visible"
            :key="t.code"
            :class="{ chapter: !t.parentCode, selected: selection.includes(t.code) }"
          >
            <input data-teaching-field
              v-if="t.status === 'MISSING'"
              type="checkbox"
              :aria-label="t.name"
              v-model="selection"
              :value="t.code"
            />
            <el-icon v-else-if="t.status === 'EXISTING'"><CircleCheck /></el-icon>
            <span v-else class="warn">!</span>
            <span
              ><b>{{ t.name }}</b> <small>{{ t.code }} · {{ t.difficulty }}</small>
              <em>{{ t.reason || t.description }}</em></span
            >
            <small v-if="reasons.has(t.code)" class="why">{{ reasons.get(t.code) }}</small>
            <small v-else :class="{ warn: t.status === 'CONFLICT' }">{{
              t.status === 'EXISTING'
                ? '已存在'
                : t.status === 'CONFLICT'
                  ? '需核对'
                  : t.parentCode
                    ? name(t.parentCode)
                    : '单元'
            }}</small>
          </label>
        </div>
      </template>
      <div v-else class="rows review">
        <h3>将新增 {{ addedSummary }} 和 {{ plan.links.length }} 条关系</h3>
        <p v-if="plan.requiredCodes.length" class="warn">
          含必要上级 {{ plan.requiredCodes.map(name).join('、') }}
        </p>
        <div class="chips">
          <span v-for="c in plan.addedCodes" :key="c">{{ name(c) }}</span>
        </div>
        <p v-if="plan.blocked.length" class="warn">以下 {{ plan.blocked.length }} 条关系将跳过</p>
        <p v-for="(e, i) in plan.blocked" :key="i">
          {{ name(e.sourceCode) }} → {{ name(e.targetCode) }} · {{ e.reason }}
        </p>
        <h3>新增连线</h3>
        <div class="link" v-for="(e, i) in plan.links" :key="i">
          {{ name(e.sourceCode) }} <small>{{ relations[e.relationType] || e.relationType }}</small>
          <el-icon><ArrowRight /></el-icon>{{ name(e.targetCode) }}
        </div>
      </div>
    </section>
    <template #footer>
      <div class="count" v-if="!plan">
        <span>已选 {{ selection.length }} 个</span>
        <el-button :disabled="!selection.length || loading" @click="selection = []">清空</el-button>
        <el-button type="primary" :disabled="!selection.length || loading" @click="review()"
          >核对变更</el-button
        >
      </div>
      <div v-else class="count">
        <span>确认后本课各班共用</span>
        <el-button :disabled="saving" @click="plan = undefined">返回选择</el-button>
        <el-button type="primary" :loading="saving" :disabled="!plan.addedCodes.length" @click="save"
          >确认补齐</el-button
        >
      </div>
    </template>
  </el-dialog>
</template>
<style scoped>
.addition {
  color: #394968;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.intro {
  margin: 0;
  padding: 11px 14px;
  background: var(--soft);
  color: var(--blue);
  border-radius: 9px;
}
.filters,
.count,
.link,
.chips {
  display: flex;
  align-items: center;
  gap: 9px;
  flex-wrap: wrap;
}
.recommend {
  margin-top: 12px;
  background: #f0f6ff;
  color: #394968;
  border-radius: 9px;
  padding: 10px 14px;
  display: flex;
  align-items: center;
  gap: 10px;
}
.recommend small {
  display: block;
}
.recommend button {
  cursor: pointer;
  flex: none;
  border: 1px solid #ced9ed;
  background: white;
  color: inherit;
  font-size: 13px;
  padding: 8px;
  border-radius: 7px;
}
.recommend button[aria-pressed='true'] {
  background: #394968;
  color: white;
}
.why {
  color: var(--muted);
}
.filters {
  margin: 15px 0 8px;
}
.filters > * {
  flex: 1 1 180px;
}
.count {
  font-size: 13px;
  color: var(--muted);
}
.count .el-button {
  margin: 0;
}
.count .el-button:first-of-type {
  margin-left: auto;
}
.rows {
  margin-top: 10px;
  overflow: auto;
  max-height: clamp(140px, 41vh, 540px);
  scrollbar-width: thin;
  padding-right: 5px;
}
.review {
  max-height: 57vh;
}
label {
  display: grid;
  grid-template-columns: 20px minmax(0, 1fr) minmax(44px, 18%);
  align-items: center;
  gap: 8px;
  border-bottom: 1px solid #dce7fc;
  padding: 12px;
}
label:has(input) {
  cursor: pointer;
}
label:hover,
.chapter {
  background: var(--wash);
}
.selected,
.chips span {
  background: var(--soft);
  color: var(--blue);
}
input {
  accent-color: var(--blue);
  width: 17px;
  height: 17px;
  margin: 0;
}
em {
  display: block;
  font-size: 13px;
  color: var(--muted);
  font-style: normal;
}
small {
  color: var(--muted);
  font-size: 12px;
}
.warn,
[role='alert'] {
  color: #975315;
}
.link {
  padding: 8px 0;
  border-bottom: 1px solid #dce7fc;
}
.chips span {
  font-size: 13px;
  padding: 4px 8px;
  border-radius: 6px;
}
</style>
