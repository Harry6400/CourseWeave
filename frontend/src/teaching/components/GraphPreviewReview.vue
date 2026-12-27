<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import GraphDraftMap from './GraphDraftMap.vue'
import { Search, Lock } from '@element-plus/icons-vue'
import type { GraphPreview, GraphSelection } from '../api/knowledge'
import { changeSelection, relationLabels, reviewIndex } from './graphReview'
import { reviewSample, triage } from './graphTriage'

const props = defineProps<{ preview: GraphPreview; busy: boolean }>()
const selection = defineModel<GraphSelection>({ required: true })
const graph = computed(() => reviewIndex(props.preview))
const tab = ref<'points' | 'relations' | 'map'>('points')
const search = ref('')
const filter = ref('全部')
const page = ref(1)
const pageSize = 15
const local = computed(() => props.preview.localReview)
const cues = computed(() => triage(props.preview))
const round = ref(0)
const spot = computed(() => reviewSample(cues.value.ordinary, round.value))
function focus(value: string) {
  search.value = ''
  filter.value = filter.value === value ? '全部' : value
}
function nextSample() {
  search.value = ''
  if (filter.value === '普通抽查') round.value++
  filter.value = '普通抽查'
  if (list.value) list.value.scrollTop = 0
}
const filters = computed(() => [
  '全部',
  '新增',
  '复用',
  '已选',
  '未选',
  ...(tab.value === 'points' ? ['优先核对', '普通抽查'] : ['新先修']),
  ...(local.value ? (tab.value === 'points' ? ['代码特征', '文字提及'] : ['变量关联', '建议先修']) : []),
])
const list = ref<HTMLElement>()
const keyword = computed(() => search.value.trim().toLowerCase())
const codes = computed(() => new Set(selection.value.nodeCodes))
const edges = computed(() => new Set(selection.value.edgeIndexes))

function match(text: string, reused: boolean, checked: boolean) {
  if (!text.includes(keyword.value)) return false
  switch (filter.value) {
    case '新增':
      return !reused
    case '复用':
      return reused
    case '已选':
      return checked
    case '未选':
      return !checked
    default:
      return true
  }
}

const points = computed(() =>
  graph.value.points.filter(
    (n) =>
      match(n.text, n.reused, codes.value.has(n.code)) &&
      (filter.value !== '优先核对' || cues.value.flags.has(n.code)) &&
      (filter.value !== '普通抽查' || spot.value.has(n.code)) &&
      (filter.value !== '代码特征' || n.basis?.kind === 'OPERATION') &&
      (filter.value !== '文字提及' || n.basis?.kind === 'MENTION'),
  ),
)
const relations = computed(() =>
  graph.value.relations.filter(
    (e) =>
      match(e.text, e.reused, edges.value.has(e.index)) &&
      (filter.value !== '新先修' || cues.value.prompts.has(e.index)) &&
      (filter.value !== '建议先修' || e.basis?.kind === 'SEQUENCE') &&
      (filter.value !== '变量关联' || e.basis?.kind === 'FLOW'),
  ),
)
const total = computed(() => (tab.value === 'points' ? points.value.length : relations.value.length))
const batch = computed(() =>
  tab.value === 'points'
    ? points.value.map((n) => n.code)
    : relations.value.filter((e) => !e.required).map((e) => e.index),
)
const selectedCount = computed(
  () => batch.value.filter((i) => (typeof i === 'number' ? edges.value.has(i) : codes.value.has(i))).length,
)
const start = computed(() => (page.value - 1) * pageSize)

function setChecked(ids: (number | string)[], checked: boolean) {
  if (tab.value === 'map') return
  selection.value = changeSelection(graph.value, selection.value, tab.value, ids, checked)
}
function highlight(text: string) {
  if (!keyword.value) return [text]
  const i = text.toLowerCase().indexOf(keyword.value)
  const end = i + keyword.value.length
  return i < 0 ? [text] : [text.slice(0, i), text.slice(i, end), text.slice(end)]
}

watch(tab, () => {
  search.value = ''
  filter.value = '全部'
})
watch([tab, search, filter], () => {
  page.value = 1
})
watch(total, (value) => {
  page.value = Math.min(page.value, Math.max(1, Math.ceil(value / pageSize)))
})
watch([page, tab, search, filter], () => {
  if (list.value) list.value.scrollTop = 0
})
</script>

<template>
  <div class="review">
    <div class="toolbar">
      <div class="switch">
        <button type="button" :aria-pressed="tab === 'points'" @click="tab = 'points'">
          知识点 <span>{{ codes.size }}/{{ graph.points.length }}</span>
        </button>
        <button type="button" :aria-pressed="tab === 'relations'" @click="tab = 'relations'">
          关系 <span>{{ edges.size }}/{{ graph.relations.length }}</span>
        </button>
        <button type="button" :aria-pressed="tab === 'map'" @click="tab = 'map'">图谱预览</button>
      </div>
      <el-input
        v-if="tab !== 'map'"
        v-model="search"
        clearable
        :prefix-icon="Search"
        aria-label="检索预览"
        :placeholder="tab === 'points' ? '搜索知识点、引文、页码或段落' : '搜索两端知识点或关系类型'"
      />
      <el-select popper-class="teaching-options" :show-arrow="false" v-if="tab !== 'map'" v-model="filter" aria-label="筛选状态">
        <el-option v-for="label in filters" :key="label" :value="label" />
      </el-select>
    </div>
    <GraphDraftMap
      v-if="tab === 'map'"
      :preview="preview"
      :selection="selection"
      :busy="busy"
      @omit="selection = changeSelection(graph, selection, 'points', [$event], false)"
    />
    <template v-else>
      <p class="tip" v-if="local && tab === 'points'">
        共分析 {{ local.units }} 条语句或段落，匹配
        {{ local.matchedUnits }} 条。请核对引文和教学说明，再到「关系」检查先修建议。
      </p>
      <p class="tip" v-else-if="local">
        同名变量仅提示可能的联系，按源码顺序分析，未运行代码。新增的先修建议默认不选。
      </p>
      <p class="tip" v-else-if="tab === 'points'">
        勾选下级会带上父级。取消父级会一并取消其下级和相关关系。复用的知识点保留原有内容。
      </p>
      <p class="tip" v-else>勾选关系会带上两端知识点。包含关系随下级勾选，已有关系保留原权重。新增先修默认不选。</p>
      <div class="checks" v-if="tab==='points' || cues.prompts.size">
        <template v-if="tab==='points'">
          <button v-if="cues.flags.size" type="button" @click="focus('优先核对')" :aria-pressed="filter==='优先核对'">
            优先核对 {{ cues.flags.size }} 项
          </button>
          <button type="button" v-if="spot.size" :aria-pressed="filter==='普通抽查'" @click="nextSample">
            {{ filter==='普通抽查' && cues.ordinary.length>3 ? '换一组' : '抽查其他 '+spot.size+' 项' }}
          </button>
          <span v-if="filter==='普通抽查'">抽查不改变勾选。未提示的内容也可能有误。</span>
          <span v-else-if="cues.prompts.size">另有 {{ cues.prompts.size }} 条新先修，请在「关系」中逐条核对。</span>
        </template>
        <button type="button" v-else @click="focus('新先修')" :aria-pressed="filter==='新先修'">
          核对新先修 {{ cues.prompts.size }} 条
        </button>
        <button type="button" v-if="['优先核对','普通抽查','新先修'].includes(filter)" @click="focus('全部')">查看全部</button>
      </div>
      <div class="batch">
        <label>
          <input data-teaching-field
            type="checkbox"
            :indeterminate="selectedCount > 0 && selectedCount < batch.length"
            :checked="batch.length > 0 && selectedCount === batch.length"
            :disabled="!batch.length || busy"
            @change="setChecked(batch, selectedCount !== batch.length)"
          />
          全选筛选结果{{ tab === 'relations' ? '中的可选关系' : '' }}（{{ batch.length }}）
        </label>
        <span aria-live="polite">共 {{ total }} 项</span>
      </div>
      <div ref="list" class="results" tabindex="0" aria-label="候选知识点和关系">
        <div v-if="!total" class="empty">
          {{
            tab === 'relations' && !graph.relations.length
              ? '材料未生成关系，可以单独导入知识点。'
              : '没有匹配项，请更换关键词或筛选条件。'
          }}
        </div>
        <template v-else-if="tab === 'points'">
          <label v-for="n in points.slice(start, start + pageSize)" :key="n.code" class="item">
            <input data-teaching-field
              type="checkbox"
              :checked="codes.has(n.code)"
              :disabled="busy"
              :aria-label="n.name"
              @change="setChecked([n.code], !codes.has(n.code))"
            />
            <span class="detail">
              <span class="headline">
                <strong>{{ n.name }}</strong>
                <span class="badge" :class="{ muted: n.reused }">{{ n.reused ? '复用' : '新增' }}</span>
                <small v-if="n.basis" class="basis"
                  >{{ n.basis.kind === 'OPERATION' ? '代码特征' : '文字提及' }} ·
                  {{ n.basis.occurrences }} 处</small
                >
                <small
                  >{{ n.difficulty }}<template v-if="n.parentCode"> · 上级 {{ n.parent }}</template></small
                >
              </span>
              <span v-if="n.description"
                >{{ n.description }}
                <small v-if="n.basis?.detail" class="rationale">{{ n.basis.detail }}</small></span
              >
              <small class="attention" v-if="cues.flags.has(n.code)">{{ n.code }} · {{ cues.flags.get(n.code) }}</small>
              <span class="quote"
                ><b>{{ n.location }}</b>
                <template v-for="(piece, i) in highlight(n.quote)" :key="i"
                  ><mark v-if="i === 1">{{ piece }}</mark
                  ><template v-else>{{ piece }}</template></template
                >
              </span>
            </span>
          </label>
        </template>
        <template v-else>
          <label
            v-for="e in relations.slice(start, start + pageSize)"
            :key="e.index"
            class="item edge"
            :class="{ locked: e.required }"
          >
            <input data-teaching-field
              type="checkbox"
              :checked="edges.has(e.index)"
              :disabled="busy || e.required"
              :aria-label="e.source + ' ' + relationLabels[e.relationType] + ' ' + e.target"
              @change="setChecked([e.index], !edges.has(e.index))"
            />
            <span class="headline">
              <strong>{{ e.source }}</strong>
              <b>→ {{ relationLabels[e.relationType] }} →</b>
              <strong>{{ e.target }}</strong>
              <span class="badge" :class="{ muted: e.reused }">{{ e.reused ? '复用' : '新增' }}</span>
              <small v-if="e.basis" class="basis">{{
                e.basis.kind === 'FLOW' ? '变量关联' : '建议先修'
              }}</small>
              <small v-if="e.basis" class="rationale">{{ e.basis.reason }}</small>
              <small v-if="!e.basis && !e.reused">权重 {{ e.weight ?? 1 }}</small>
              <template v-if="cues.prompts.has(e.index)">
                <small class="attention">{{ cues.prompts.get(e.index) }}</small>
                <small class="sources" v-for="code in [e.sourceCode,e.targetCode]" :key="code">
                  <b>{{ graph.byCode.get(code)?.location }}</b>　{{ graph.byCode.get(code)?.quote }}
                </small>
              </template>
              <small v-if="e.required"
                ><el-icon><Lock /></el-icon> 随下级勾选</small
              >
            </span>
          </label>
        </template>
      </div>
      <el-pagination
        v-if="total > pageSize"
        v-model:current-page="page"
        :total="total"
        :page-size="pageSize"
        size="small"
        :pager-count="5"
        layout="prev, pager, next"
      />
    </template>
  </div>
</template>

<style scoped>
.checks { display:flex; gap:5px 12px; flex-wrap:wrap; align-items:center; margin:0 0 10px; color:var(--muted); font-size:12px }
.checks button { color:var(--blue); background:var(--soft); padding:4px 9px; border:1px solid transparent; border-radius:6px; cursor:pointer; font:inherit }
.checks button[aria-pressed=true] { border-color:currentColor }
.attention { color:#8a5004; line-height:1.6; flex-basis:100%; font-weight:500 }
.sources { flex-basis:100%; overflow-wrap:anywhere; line-height:1.6 }
.toolbar {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) 104px;
  align-items: center;
  gap: 10px;
}
.switch {
  display: flex;
  background: var(--soft);
  border-radius: 8px;
  padding: 3px;
}
.switch button {
  font: inherit;
  font-weight: 600;
  background: none;
  color: var(--muted);
  border: none;
  padding: 5px 10px;
  border-radius: 6px;
  cursor: pointer;
}
.switch button[aria-pressed='true'] {
  background: white;
  color: var(--blue);
  box-shadow: 0 1px 4px #172c451a;
}
.switch span {
  font-size: 12px;
  margin-left: 4px;
  font-variant-numeric: tabular-nums;
}
.tip {
  margin: 10px 0;
  font-size: 13px;
}
.batch,
.headline,
.batch label,
.item {
  display: flex;
  align-items: center;
  gap: 8px;
}
.batch,
.results {
  border: 1px solid var(--line);
}
.batch {
  justify-content: space-between;
  padding: 8px 13px;
  background: var(--wash);
  border-radius: 8px 8px 0 0;
  color: var(--muted);
  font-size: 13px;
}
.batch label,
.item {
  cursor: pointer;
}
input {
  width: 16px;
  height: 16px;
  accent-color: var(--blue);
  flex-shrink: 0;
  margin: 0;
  cursor: inherit;
}
.results {
  height: clamp(165px, calc(90dvh - 410px), 480px);
  overflow: auto;
  overscroll-behavior: contain;
  border-radius: 0 0 8px 8px;
  border-top: 0;
}
.item {
  padding: 13px;
  align-items: flex-start;
}
.item + .item {
  border-top: 1px solid var(--line);
}
.item:hover {
  background: var(--wash);
}
.item input {
  margin-top: 4px;
}
.detail {
  display: grid;
  flex: 1;
  gap: 5px;
  font-size: 13px;
  min-width: 0;
}
.headline {
  flex-wrap: wrap;
  row-gap: 4px;
}
strong {
  font-size: 15px;
  color: var(--ink);
}
small {
  font-size: 13px;
  color: var(--muted);
}
.badge {
  font-size: 12px;
  color: var(--blue);
  background: var(--soft);
  padding: 0 7px;
  border-radius: 4px;
}
.basis {
  font-size: 12px;
  color: var(--muted);
  background: #ecf5ff;
  padding: 0 7px;
  border-radius: 4px;
}
.rationale {
  flex-basis: 100%;
  line-height: 1.55;
}
.quote {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.muted {
  background: var(--wash);
  color: var(--muted);
}
.quote {
  background: var(--soft);
  border-left: 3px solid #486fd0;
  color: var(--blue);
  padding: 6px 10px;
  border-radius: 0 5px 5px 0;
}
b {
  color: var(--blue);
}
.quote b {
  margin-right: 10px;
}
mark {
  background: #ffe8a4;
}
.locked {
  cursor: default;
}
.empty {
  display: grid;
  place-items: center;
  text-align: center;
  height: 100%;
}
.el-pagination {
  justify-content: center;
  margin-top: 8px;
}
@media (max-width: 680px) {
  .toolbar {
    grid-template-columns: minmax(0, 1fr) 88px;
  }
  .switch {
    grid-column: 1/-1;
  }
  .switch button {
    flex: 1;
    padding: 5px;
    font-size: 12px;
  }
  .batch,
  .item {
    padding: 8px;
    gap: 5px;
  }
  .batch {
    flex-wrap: wrap;
  }
}
</style>
