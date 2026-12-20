<script setup lang="ts">
import { computed, inject, nextTick, ref, shallowRef, watch } from 'vue'
import { routerKey } from 'vue-router'
import {
  ArrowRight,
  Collection,
  Document,
  EditPen,
  Finished,
  VideoPlay,
  VideoPause,
} from '@element-plus/icons-vue'
import type { GraphInsight } from '../api/graphInsight'
import { getNodeUsage, type NodeUsageResult } from '../api/nodeUsage'
import { citationChoices, citationPosition, usageMatches } from '../flow/citation'
import { focusCitation } from '../flow/citationReturn'
import { actionRoute } from '../flow/actionRoute'
import type { Focus } from './classFocus'
import { useGraphMotion } from '../graph/atlas/motion'
import { noConclusion } from '../graph/insight'

const props = defineProps<{ report: GraphInsight; focus: Focus; returnLink?: string }>()
const router = inject(routerKey, null)
let returning = props.returnLink
const { enabled, moving } = useGraphMotion()
const active = ref<string | undefined>(returning ? 'resources' : undefined)
const playing = ref(false)
const loading = ref(false)
const detail = ref<HTMLElement>()
watch(
  active,
  (id, old) => {
    // Reveal the controls and detail on the first user action only. Later beats
    // must not pull the viewport back if the teacher has scrolled elsewhere.
    if (!id || old || !detail.value) return
    if (detail.value.getBoundingClientRect().bottom > window.innerHeight) {
      detail.value.scrollIntoView?.({ block: 'nearest', behavior: moving.value ? 'smooth' : 'instant' })
    }
  },
  { flush: 'post' },
)
const record = computed(() => props.focus.record)
const steps = computed(() => {
  const r = record.value
  return [
    { id: 'resources', title: '确认引文', icon: Document, value: r.quotes, unit: '条', link: '核对资料' },
    { id: 'design', title: '关联设计', icon: EditPen, value: r.designs, unit: '份',
      link: r.designs ? '查看关联设计' : '带入本班设计' },
    { id: 'observe', title: '课堂观察', icon: Collection, value: r.observed, unit: '人次',
      link: r.observed ? '查看观察' : r.designs ? '登记课堂观察' : '核对关联设计' },
    {
      id: 'retest',
      title: '独立复测',
      icon: Finished,
      value: r.passed + r.needsPractice,
      unit: '人次',
      link: '核对复测',
    },
  ].map((step) => ({
    ...step,
    partial: step.id === 'resources' ? props.report.partialMaterials : props.report.partialNotebook,
    to: actionRoute(
      props.report,
      r.nodeId,
      step.id === 'resources' ? 'resources'
        : step.id === 'design' ? (r.designs ? 'design' : 'append')
        : step.id === 'retest' ? 'retests' : (r.observed || r.designs ? 'observations' : 'design'),
    ),
  }))
})
const step = computed(() => steps.value.find((s) => s.id === active.value))
const usage = shallowRef<NodeUsageResult>()
const note = ref('')
const citations = computed(() => usage.value ? citationChoices(usage.value, props.report) : [])
const position = ref(0)
const citation = computed(() => citations.value[position.value])
const designs = computed(
  () =>
    usage.value?.designs.filter(
      (plan) =>
        plan.classOpen &&
        plan.classId === props.report.classId &&
        plan.graphVersion === props.report.graphVersion,
    ) ?? [],
)

const cursor = computed(() => steps.value.findIndex((s) => s.id === active.value))
const final = computed(() => cursor.value === steps.value.length - 1)
const playable = computed(() => {
  const current = step.value
  if (!current?.value || current.partial) return false
  if (current.id === 'resources') return !!citation.value && !usage.value?.partial
  if (current.id === 'design') return !!designs.value.length && !usage.value?.partial
  return true
})
const label = computed(() => {
  if (playing.value) return '暂停回放'
  if (!enabled.value) return !step.value || final.value ? '逐步查看' : '下一步'
  if (final.value) return '重新回放'
  return step.value && playable.value ? '继续回放' : '回放依据'
})
function toggleReview() {
  if (playing.value) {
    playing.value = false
    return
  }
  if (!enabled.value) {
    active.value = steps.value[final.value ? 0 : cursor.value + 1].id
    return
  }
  if (!step.value || final.value || !playable.value) active.value = steps.value[0].id
  playing.value = moving.value
}
function show(id: string) {
  playing.value = false
  active.value = active.value === id ? undefined : id
}

// Only read a location or lesson title when opened. Keep the result bound to the
// current topic and class; even two classes with identical names have different access.
watch(
  [() => props.report, () => props.focus.node.id],
  ([report, node], [prior, priorNode]) => {
    playing.value = false
    loading.value = false
    if (node !== priorNode || report.classId !== prior.classId || report.courseId !== prior.courseId ||
        report.graphVersion !== prior.graphVersion) active.value = undefined
    usage.value = undefined
    position.value = 0
    note.value = ''
  },
  { flush: 'sync' },
)
watch(step, async (selected, _, onCleanup) => {
  if (!selected?.value || usage.value || !['resources', 'design'].includes(selected.id)) return
  const href = returning
  returning = undefined
  const controller = new AbortController()
  loading.value = true
  onCleanup(() => {
    controller.abort()
    loading.value = false
  })
  note.value = '正在核对本班可见范围…'
  const { courseId, graphVersion } = props.report
  const nodeId = record.value.nodeId
  try {
    const { data } = await getNodeUsage(courseId, nodeId, graphVersion, controller.signal, props.report.classId)
    if (controller.signal.aborted) return
    if (
      !usageMatches(data, props.report, nodeId) ||
      !Array.isArray(data.materials) ||
      !Array.isArray(data.designs)
    )
      throw Error('stale')
    usage.value = data
    note.value = data.partial ? '仅核对到部分记录。' : ''
    if (href && router) {
      const match = citationPosition(citations.value, router, href)
      if (match < 0) note.value += '上次查看的引文已变化，请重新选择。'
      else position.value = match
    }
  } catch {
    if (!controller.signal.aborted) note.value = '无法核对最新的关联明细，请刷新工作台。'
  } finally {
    if (!controller.signal.aborted) loading.value = false
  }
  if (href && !controller.signal.aborted) {
    await nextTick()
    if (!controller.signal.aborted) focusCitation(detail.value, href)
  }
}, { immediate: true })
// Never advance past an unresolved or incomplete source. This is a replay
// of verified per-topic counts, not a timeline of individual students.
const dwell = 4400
watch(
  [playing, moving, step, loading, playable],
  (_, __, onCleanup) => {
    if (!playing.value) return
    if (!moving.value || final.value) {
      playing.value = false
      return
    }
    if (loading.value) return
    if (!playable.value) {
      playing.value = false
      return
    }
    const timer = window.setTimeout(() => {
      active.value = steps.value[cursor.value + 1].id
    }, dwell)
    onCleanup(() => window.clearTimeout(timer))
  },
  { flush: 'post' },
)
</script>

<template>
  <section class="trail" :aria-label="focus.node.nodeName + '的本班教学记录'">
    <div class="strip" :class="{ still: !moving }">
      <button type="button" class="play" @click="toggleReview">
        <el-icon><VideoPause v-if="playing" /><VideoPlay v-else /></el-icon>
        {{ label }}
      </button>
      <div class="steps">
        <div
          v-for="(s, i) in steps"
          :key="s.id"
          class="step"
          :class="{ known: s.value, connected: i > 0 && s.value && steps[i - 1].value }"
        >
          <button
            type="button"
            :aria-expanded="active === s.id"
            :title="'查看' + s.title"
            @click="show(s.id)"
          >
            <i
              v-if="playing && !loading && active === s.id && playable"
              class="elapsed"
              aria-hidden="true"
              :style="{ animationDuration: dwell + 'ms' }"
            ></i>
            <el-icon><component :is="s.icon" /></el-icon>
            <span>{{ s.title }}</span>
            <b>{{ s.partial && !s.value ? '待核对' : (s.partial ? '≥' : '') + s.value + ' ' + s.unit }}</b>
          </button>
        </div>
      </div>
    </div>
    <div
      v-if="step"
      ref="detail"
      tabindex="-1"
      class="detail"
      :class="{ motion: moving }"
      aria-live="polite"
      @focusin="playing = false"
      @pointerdown="playing = false"
    >
      <div class="source" :key="step.id">
        <div class="caption">
          <b>0{{ cursor + 1 }} / 04</b> {{ focus.node.nodeName }} · {{ step.title }}
          <span v-if="!loading && !playable && !final">请先核对本环节</span>
        </div>
        <template v-if="step.id === 'resources'">
          <template v-if="step.value">
            <p v-if="note">{{ note }}</p>
            <template v-if="citation">
              <div v-if="citations.length > 1" class="places">
                <button type="button" aria-label="上一条确认引文" :disabled="position === 0" @click="position--">上一条</button>
                {{ position + 1 }} / {{ citations.length }}
                <button type="button" aria-label="下一条确认引文" :disabled="position + 1 >= citations.length"
                  @click="position++">下一条</button>
              </div>
              <RouterLink :to="citation.route">
                {{ citation.file.title }} #{{ citation.file.id }} · 第 {{ citation.file.revision }} 版 ·
                {{ citation.place.location || '核对原文' }}
              </RouterLink>
              <RouterLink v-if="citation.more" :to="citation.more">核对本版全部引文</RouterLink>
              <p class="quote">{{ citation.place.quote }}</p>
              <RouterLink
                :to="{
                  path: '/teacher/studio',
                  query: {
                    map: report.courseId,
                    classId: report.classId,
                    topics: String(focus.node.id),
                    v: report.graphVersion,
                    materials: String(citation.file.id),
                  },
                }"
              >
                带上这份资料备课
              </RouterLink>
            </template>
            <p v-else-if="usage">当前未核对到本班可见的原文，请核对资料版本与范围。</p>
          </template>
          <p v-else>
            {{ step.partial ? '本班原文尚未核对完整。' : '还没有确认过的本班引文，可按当前知识点检查资料。' }}
          </p>
        </template>
        <template v-else-if="step.id === 'design'">
          <template v-if="step.value">
            <p v-if="note">{{ note }}</p>
            <p v-if="designs[0]">
              {{ designs[0].archived ? '存档' : '当前' }} · {{ designs[0].title || '未命名设计' }}
            </p>
            <p v-else-if="usage">请到本班教案库核对图谱版本。</p>
            <RouterLink
              :to="{ path: '/teacher/studio', query: { classId: report.classId, panel: 'library' } }"
            >
              打开本班教案库
            </RouterLink>
          </template>
          <p v-else>
            {{
              step.partial ? '本班设计记录尚未核对完整。' : '可以把所选点追加到当前教学设计，保留原来的选点。'
            }}
          </p>
        </template>
        <template v-else>
          <p v-if="step.partial">本班记录不全，以下仅为已核对人次。</p>
          <p v-if="step.id === 'observe'">
            观察 {{ record.observed }} 人次，待复测 {{ record.pending }} 人次，未明确结论
            {{ noConclusion(record) }} 人次。
          </p>
          <template v-else>
            <p>已核实通过 {{ record.passed }} 人次，仍需复练 {{ record.needsPractice }} 人次。</p>
            <div class="split" v-if="step.value" aria-hidden="true">
              <i :style="{ flex: record.passed }"></i><i :style="{ flex: record.needsPractice }"></i>
            </div>
            <p class="next">备课建议 · {{ focus.title }}</p>
          </template>
          <small>同一作业、知识点和学生代号只取最新观察，不代表全班掌握率。</small>
        </template>
      </div>
      <RouterLink :to="step.to"
        >{{ step.link }} <el-icon><ArrowRight /></el-icon
      ></RouterLink>
    </div>
  </section>
</template>

<style scoped>
.trail {
  container-type: inline-size;
  margin-top: 14px;
  min-width: 0;
}
.steps {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  align-items: center;
  gap: 18px;
}
.step {
  position: relative;
}
.step:not(:first-child)::before {
  content: '';
  position: absolute;
  width: 16px;
  left: -17px;
  top: 50%;
  border-top: 1px dashed #94a2bd;
}
.step.connected::before {
  border-top: 2px solid #486fd0;
}
button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 6px;
  min-height: 44px;
  width: 100%;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--muted);
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}
button .el-icon {
  font-size: 18px;
  color: var(--muted);
  background: var(--wash);
  padding: 7px;
  border-radius: 50%;
  box-sizing: content-box;
  flex-shrink: 0;
}
.known button .el-icon {
  color: var(--blue);
  background: var(--soft);
}
.known:nth-child(2) button .el-icon {
  color: #446aad;
  background: #ebf2ff;
}
.known:nth-child(3) button .el-icon {
  color: #7356a2;
  background: #f1edff;
}
.known:nth-child(4) button .el-icon {
  color: #a26015;
  background: #fff2dd;
}
button b {
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}
.known button b {
  color: var(--ink);
}
button:hover,
button[aria-expanded='true'] {
  background: var(--soft);
  color: var(--blue);
}
button:focus-visible,
a:focus-visible {
  outline: 3px solid var(--blue);
  outline-offset: 2px;
}
.detail {
  min-height: 116px;
  scroll-margin-block: 12px;
  background: var(--wash);
  border-radius: 10px;
  padding: 12px 16px;
  display: flex;
  gap: 8px 20px;
  align-items: center;
  flex-wrap: wrap;
  margin-top: 8px;
  font-size: 13px;
  line-height: 1.6;
}
.source {
  min-width: 0;
  flex: 1 1 270px;
  overflow-wrap: anywhere;
}
a {
  color: var(--blue);
  text-decoration: none;
  font-weight: 600;
}
a:hover {
  text-decoration: underline;
}
.detail > a {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-block: 5px;
}
small {
  font-size: 12px;
  color: var(--muted);
}
p {
  margin: 0;
}
.quote {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.places {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
}
.places button { width: auto; min-height: 32px; }
.places button:disabled { opacity: .55; cursor: default; }
@container (max-width:824px) {
  button {
    display: grid;
    grid-template-columns: auto auto;
    align-content: center;
    gap: 2px 7px;
    text-align: left;
    font-size: 12px;
  }
  button .el-icon {
    grid-row: span 2;
    font-size: 16px;
  }
  button b {
    font-size: 13px;
  }
}
@container (max-width:524px) {
  .steps {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    row-gap: 5px;
  }
  .step:nth-child(3)::before {
    display: none;
  }
}
@media (prefers-reduced-motion: no-preference) {
  .strip:not(.still) .connected::before {
    animation: trace 0.85s ease-out both;
    transform-origin: left;
  }
  .connected:nth-child(3)::before {
    animation-delay: 0.2s;
  }
  .connected:nth-child(4)::before {
    animation-delay: 0.4s;
  }
  @keyframes trace {
    from {
      transform: scaleX(0);
    }
    to {
      transform: scaleX(1);
    }
  }
}

.strip {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  align-items: center;
  gap: 10px;
}
.strip .play {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--blue);
  min-height: 34px;
  width: 102px;
  border: 1px solid #b8ccf5;
  background: linear-gradient(110deg, var(--wash), #fff);
  border-radius: 18px;
  font-weight: 600;
  font-size: 13px;
}
.strip .play:hover {
  background: var(--soft);
}
.strip .play .el-icon {
  font-size: 16px;
  color: inherit;
  background: none;
  padding: 0;
}
.step button {
  position: relative;
  overflow: hidden;
}
.elapsed {
  position: absolute;
  inset: auto 4px 0;
  height: 3px;
  background: linear-gradient(90deg, #849fdf, var(--blue));
  animation: trace linear both;
  transform-origin: left;
}
.caption {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 4px;
}
.caption b,
.next {
  color: var(--blue);
  font-weight: 650;
}
.caption span {
  color: #9a580f;
}
.split {
  display: flex;
  overflow: hidden;
  border-radius: 4px;
  max-width: 348px;
  height: 6px;
  margin: 7px 0 9px;
}
.split i {
  background: var(--blue);
}
.split i + i {
  background: #e69a50;
}
.motion .source {
  animation: reveal 0.29s ease-out both;
}
.motion .split {
  animation: trace 0.68s ease-out both;
  transform-origin: left;
}
@keyframes reveal {
  from {
    opacity: 0.38;
    transform: translateY(5px);
  }
}
@container (max-width:950px) {
  .strip {
    grid-template-columns: minmax(0, 1fr);
    gap: 4px;
  }
  .strip .play {
    justify-self: start;
    margin-bottom: 3px;
  }
}
</style>
