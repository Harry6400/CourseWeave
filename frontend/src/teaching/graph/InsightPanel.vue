<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowRight, Clock, Close, Document, VideoPlay } from '@element-plus/icons-vue'
import type { GraphInsight } from '../api/graphInsight'
import ConfirmedSources from '../components/ConfirmedSources.vue'
import { actionRoute } from '../flow/actionRoute'
import { layers, noConclusion, type InsightProjection, type Layer, type Reach, type Tone } from './insight'

const props = defineProps<{
  report?: GraphInsight
  view?: InsightProjection
  reach?: Reach
  selected?: number
  focus?: Tone
  message: string
  hasRooms: boolean
  classId?: number
  allowJoin: boolean
  returnLink?: string
}>()
const layer = defineModel<Layer>('layer', { required: true })
const emit = defineEmits<{
  close: []
  join: []
  retry: []
  design: [id: number]
  review: []
  plan: []
  locate: [id: number]
  trace: [start: number, target: number]
}>()
const practiceCount = computed(() => props.report?.nodes.filter((n) => n.needsPractice > 0).length ?? 0)
const planDisabled = computed(() =>
  props.report?.partialNotebook ? '请先核对旧版设计或未匹配的记录' : props.reach?.reason,
)
const active = computed(() => props.view?.byId.get(props.selected ?? 0))
const record = computed(() => active.value?.record)
const canRead = computed(() => !!record.value?.quotes || props.report?.partialMaterials)
const quotesOpen = ref(!!props.returnLink)
const following = computed(() => {
  if (!props.reach?.targets || !active.value || !props.view) return []
  const targets = props.reach.targets(active.value.node.id)
  return targets.slice(0, 4).map((id) => props.view!.byId.get(id)!.node)
})
const segments = computed(() => {
  const row = record.value
  return !row
    ? []
    : [
        { label: '独立通过', amount: row.passed, color: '#198875' },
        { label: '需复练', amount: row.needsPractice, color: '#ce6238' },
        { label: '待复测', amount: row.pending, color: '#dc9624' },
        { label: '未核实', amount: noConclusion(row), color: '#7b7fb4' },
      ]
})
const title = computed(
  () => props.view?.legend.find((item) => item.tone === props.focus)?.label ?? layers[layer.value],
)
const partial = computed(() => {
  const r = props.report
  if (!r) return ''
  return [r.partialMaterials && '引文未全部读取', r.partialNotebook && '旧版设计或无法核对的记录未计入']
    .filter(Boolean)
    .join('，')
})
function count(value: number, partial: boolean) {
  return partial ? (value ? '≥' + value : '—') : value
}
const rows = ref(6)
const pane = ref<HTMLDivElement>()
watch(
  () => props.view,
  () => {
    rows.value = 6
  },
)
watch([() => props.selected, () => props.classId], () => {
  quotesOpen.value = false
  if (pane.value) pane.value.scrollTop = 0
})
watch(() => props.report, (_, previous) => {
  if (previous) quotesOpen.value = false
})
</script>

<template>
  <aside class="inspector insight-panel" aria-label="班级视角详情">
    <header>
      <b>班级视角</b>
      <small v-if="report">备课记录 V{{ report.revision }}</small>
      <button aria-label="关闭班级视角" title="返回知识点详情" @click="emit('close')">
        <el-icon><Close /></el-icon>
      </button>
    </header>
    <div ref="pane" class="pane">
      <p v-if="!hasRooms" role="status">本课暂时没有开放的教学班。开放教学班后可查看引文和复测分布。</p>
      <p v-else-if="!classId" role="alert">原教学班已不可用，请重新选择本课的开放教学班。</p>
      <div v-else-if="message" role="alert" class="notice">
        {{ message }} <button @click="emit('retry')">刷新图谱并重试</button>
      </div>
      <p v-else-if="!view || !report" role="status">正在核对本班资料和备课记录…</p>
      <p v-else-if="!view.byId.size">图谱里还没有已确认的知识点。</p>
      <template v-else>
        <p v-if="partial" role="status" class="notice">{{ partial }}。相关数量为下限，横线表示无法确认。</p>
        <div v-if="practiceCount" class="plan">
          <button type="button" aria-label="安排回讲" :disabled="!!planDisabled" @click="emit('plan')">
            <el-icon><Clock /></el-icon>安排回讲 <small>本班 {{ practiceCount }} 个复练点</small
            ><el-icon><ArrowRight /></el-icon>
          </button>
          <small v-if="planDisabled">{{ planDisabled }}</small>
        </div>
        <template v-if="active && record">
          <h2>
            {{ active.node.nodeName }}
            <span :style="{ color: active.badge.ink, background: active.badge.soft }">{{
              active.badge.text
            }}</span>
          </h2>
          <div class="metrics">
            <button :aria-pressed="layer === 'material'" @click="layer = 'material'">
              <b>{{ count(record.quotes, report.partialMaterials) }}</b
              >引文段数
            </button>
            <button :aria-pressed="layer === 'design'" @click="layer = 'design'">
              <b>{{ count(record.designs, report.partialNotebook) }}</b
              >设计份数
            </button>
            <button :aria-pressed="layer === 'observation'" @click="layer = 'observation'">
              <b>{{ count(record.observed, report.partialNotebook) }}</b
              >观察人次
            </button>
          </div>
          <div v-if="canRead || allowJoin || record.designs || record.observed" class="targets topic-actions">
            <button v-if="canRead" type="button" :aria-expanded="quotesOpen" @click="quotesOpen = !quotesOpen">
              <el-icon><Document /></el-icon>{{ quotesOpen ? '收起引文' : '确认引文' }}
            </button>
            <button v-if="allowJoin" type="button" @click="emit('join')">
              <el-icon><VideoPlay /></el-icon>反例试讲
            </button>
            <RouterLink v-if="layer === 'design' && record.designs"
              :to="actionRoute(report, active.node.id, 'design')">查看关联设计</RouterLink>
            <RouterLink v-else-if="layer === 'observation' && (record.observed || record.designs)"
              :to="actionRoute(report, active.node.id, 'observations')">
              {{ record.observed ? '查看课堂观察' : '登记课堂观察' }}
            </RouterLink>
            <RouterLink v-else-if="layer === 'retest' && record.observed"
              :to="actionRoute(report, active.node.id, 'retests')">核对复测安排</RouterLink>
          </div>
          <ConfirmedSources v-if="canRead && quotesOpen" :report="report" :node-id="active.node.id" :return-link="returnLink" />
          <button class="retest" :aria-pressed="layer === 'retest'" @click="layer = 'retest'">
            <strong>独立复测</strong>
            <span v-if="report.partialNotebook && !record.observed">暂无可核实记录</span>
            <span v-else-if="record.observed"
              >已核实 {{ record.passed + record.needsPractice }} / {{ record.observed }} 人次</span
            >
            <span v-else>待补观察</span>
          </button>
          <template v-if="record.observed">
            <div class="bar" aria-hidden="true">
              <i v-for="s in segments" :key="s.label" :style="{ flex: s.amount, background: s.color }"></i>
            </div>
            <div class="segments">
              <span v-for="s in segments" :key="s.label"
                ><i :style="{ background: s.color }" />{{ s.label }} {{ s.amount }}</span
              >
            </div>
          </template>
          <p v-else>
            {{
              report.partialNotebook
                ? '本轮未匹配到可核对的观察。'
                : '本点尚无课堂观察。先记录解释与测试过程，再安排独立变式。'
            }}
          </p>
          <details>
            <summary>查看统计口径</summary>
            <p>
              只计本班可见的最新版已确认引文，以及本版图谱关联的已保存设计。观察按作业和知识点分开统计，每个代号取最新一条。同一代号做两份作业计两人次。
            </p>
            <p>
              复测只把有变式和依据的独立通过、独立需练习计作已核实。未核实含未安排、缺席、未答和证据不足。不能外推全班掌握率。
            </p>
            <p>
              图例计已确认知识点。同一点可同时需复练、待复测或有未核实记录，默认先显示需复练。只有通过记录时归入已核实。
            </p>
          </details>
          <div v-if="following.length" class="impact">
            <h3>后续可达 {{ active.reach }} 个知识点</h3>
            <p>只沿先修关系去重，点击查看最短链。</p>
            <div class="targets">
              <button
                v-for="target in following"
                :key="target.id"
                @click="emit('trace', active.node.id, target.id)"
              >
                {{ target.nodeName }} <el-icon><ArrowRight /></el-icon>
              </button>
              <span v-if="(active.reach ?? 0) > following.length"
                >另有 {{ (active.reach ?? 0) - following.length }} 个</span
              >
            </div>
          </div>
        </template>
        <p v-else>在图谱上选择已确认的知识点，查看本班记录。</p>
        <section class="queue">
          <h3>
            全课定位 <small>{{ title }} · {{ view.ranked.length }} 个点</small>
          </h3>
          <p>{{ reach?.reason || '同类中，后续可达点多的排在前面。' }}</p>
          <button
            v-for="item in view.ranked.slice(0, rows)"
            :key="item.node.id"
            :aria-current="item.node.id === selected"
            class="entry"
            @click="emit('locate', item.node.id)"
          >
            <b>{{ item.node.nodeName }}</b>
            <small v-if="item.reach">后续 {{ item.reach }}</small>
            <span :style="{ color: item.badge.ink }">{{ item.badge.text }}</span>
          </button>
          <button v-if="rows < view.ranked.length" class="more" @click="rows += 20">查看更多</button>
        </section>
      </template>
    </div>
    <footer v-if="report">
      <el-button type="primary" :disabled="!active" @click="active && emit('design', active.node.id)"
        >带入本班备课</el-button
      >
      <el-button @click="emit('review')">本班复盘</el-button>
    </footer>
  </aside>
</template>

<style scoped>
.insight-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
  border-left: 1px solid var(--line);
  color: var(--ink);
  font-size: 13px;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
header,
footer,
h2,
h3,
.retest,
.targets,
.targets button,
.entry,
.segments span {
  display: flex;
  align-items: center;
  gap: 7px;
}
header {
  height: 55px;
  flex: none;
  padding: 0 15px 0 18px;
  border-bottom: 1px solid var(--line);
  color: var(--teal);
  font-size: 14px;
}
small,
p,
.segments,
.targets span,
details {
  font-size: 12px;
  color: var(--muted);
  font-weight: 400;
  line-height: 1.65;
}
button:not(.el-button) {
  font-size: inherit;
  background: none;
  border: none;
  border-radius: 7px;
  padding: 0;
  color: inherit;
}
.plan {
  margin-bottom: 14px;
}
.plan button:not(.el-button) {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  background: var(--soft);
  color: var(--blue);
  padding: 8px 9px;
  font-weight: 600;
}
.plan button small {
  margin-left: auto;
  color: inherit;
}
.plan button:disabled {
  opacity: 0.6;
}
header button {
  margin-left: auto;
  width: 28px;
  height: 28px;
}
.pane {
  overflow: auto;
  scrollbar-width: thin;
  padding: 16px 17px;
  flex: 1;
}
p {
  margin: 5px 0 9px;
}
h2,
h3 {
  margin: 0;
  justify-content: space-between;
}
h2 {
  font-size: 17px;
}
h2 span {
  font-size: 12px;
  font-weight: 600;
  border-radius: 5px;
  padding: 4px 7px;
  white-space: nowrap;
}
h3 {
  font-size: 13px;
}
.metrics,
.segments {
  display: grid;
  gap: 5px;
  grid-template-columns: repeat(3, minmax(0, 1fr));
}
.metrics {
  margin: 12px 0 14px;
}
.metrics button:not(.el-button) {
  font-size: 12px;
  padding: 8px 3px;
  background: var(--wash);
  color: var(--muted);
}
.metrics b {
  display: block;
  color: var(--ink);
  font-size: 17px;
  margin-bottom: 3px;
}
button.retest {
  justify-content: space-between;
  width: 100%;
  line-height: 1.9;
}
.retest span {
  font-size: 12px;
}
.retest[aria-pressed='true'] strong {
  color: var(--teal);
}
.bar {
  display: flex;
  height: 6px;
  border-radius: 6px;
  overflow: hidden;
  margin: 6px 0 9px;
}
.segments {
  grid-template-columns: 1fr 1fr;
  gap: 3px;
}
.segments i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}
details {
  margin: 8px 0;
}
summary {
  cursor: pointer;
  color: var(--muted);
}
.impact,
.queue {
  border-top: 1px solid var(--line);
  margin-top: 14px;
  padding-top: 13px;
}
.targets {
  flex-wrap: wrap;
}
.topic-actions,
.excerpt {
  margin-bottom: 12px;
}
.targets button:not(.el-button), .topic-actions a {
  background: var(--soft);
  font-size: 12px;
  color: var(--blue);
  padding: 5px 8px;
}
button.entry {
  width: 100%;
  text-align: left;
  padding: 8px 5px;
  line-height: 1.4;
}
.entry b {
  flex: 1;
  font-weight: 500;
}
.entry small,
.entry span {
  font-size: 12px;
  white-space: nowrap;
}
.entry span {
  font-weight: 600;
}
.insight-panel button.more {
  color: var(--teal);
  padding: 8px 5px;
}
.notice {
  font-size: 12px;
  line-height: 1.6;
  color: #85500e;
  padding: 9px;
  background: #fff6e8;
  border-radius: 8px;
}
.notice button {
  text-decoration: underline;
}
footer {
  padding: 12px 16px;
  flex: none;
  border-top: 1px solid var(--line);
}
footer .el-button {
  margin: 0;
  flex: 1;
  font-size: 13px;
  padding: 0 6px;
}
.insight-panel button:not(.el-button):hover,
.insight-panel .entry[aria-current='true'],
.insight-panel .metrics button[aria-pressed='true'] {
  background: var(--soft);
  color: var(--teal);
}
@media (max-width: 1010px) {
  .insight-panel {
    max-height: 560px;
    min-height: 260px;
    border-left: 0;
    border-top: 1px solid var(--line);
  }
}
</style>
