<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { getResourceTracking, type ResourceTracking, type ResourceTrackingSegment } from '../api/resources'
import { errorMessage } from './materialSource'

const props = defineProps<{ id: number; canSeek: boolean }>()
const emit = defineEmits<{ seek: [seconds: number] }>()
const tracking = ref<ResourceTracking>()
const loading = ref(true)
const retry = ref(0)
const error = ref('')
const focused = ref(0)
const metrics = [
  { key: 'watchIntensity', label: '观看覆盖', color: '#087568' },
  { key: 'replayIntensity', label: '重播强度', color: '#4168af' },
  { key: 'skipIntensity', label: '跳过占比', color: '#bc6b11' },
] as const
const rows = computed(() => tracking.value?.heatmap?.filter(item =>
  item.label && metrics.some(metric => Number.isFinite(item[metric.key]))) ?? [])
const selected = computed(() => rows.value[focused.value])
const visible = computed(() => [
  { label: '重复观看', entries: tracking.value?.repeatedSegments },
  { label: '跳过片段', entries: tracking.value?.skippedSegments },
])
watch([() => props.id, retry], async ([id], _, onCleanup) => {
  let stale = false
  onCleanup(() => { stale = true })
  loading.value = true
  error.value = ''
  tracking.value = undefined
  focused.value = 0
  try {
    const result = await getResourceTracking(id)
    if (result.data.resourceId !== id) throw new Error('资料已变更，请重新打开预览')
    if (!stale) tracking.value = result.data
  } catch (e) {
    if (!stale) error.value = errorMessage(e, '播放记录暂不可用，请重试')
  } finally {
    if (!stale) loading.value = false
  }
}, { immediate: true })

function duration(seconds: number) {
  if (!Number.isFinite(seconds) || seconds < 0) return '—'
  const h = Math.floor(seconds / 3600)
  const m = Math.floor(seconds / 60) % 60
  const s = Math.round(seconds % 60)
  return (h ? h + ' 时 ' : '') + (h || m ? m + ' 分 ' : '') + s + ' 秒'
}
const percent = (value?: number) => value != null && Number.isFinite(value) ? value + '%' : '—'
const summary = (row: ResourceTrackingSegment) =>
  [row.label, ...metrics.map(m => m.label + ' ' + percent(row[m.key]))].join('，')
function move(event: KeyboardEvent, delta: number) {
  const current = event.currentTarget as HTMLButtonElement
  const next = delta > 0 ? current.nextElementSibling : current.previousElementSibling
  if (next instanceof HTMLButtonElement) next.focus()
}
</script>

<template>
  <section class="tracking" aria-label="视频学习追踪" :aria-busy="loading">
    <h3>视频学习追踪</h3>
    <p v-if="loading" role="status">正在读取播放记录…</p>
    <div v-else-if="error" role="alert">
      <p>{{ error }}</p>
      <el-button @click="retry++">重新加载</el-button>
    </div>
    <p v-else-if="!tracking?.learnerCount" role="status">暂无学生播放记录。学生观看视频后，这里会显示观看时长和片段分布。</p>
    <template v-else>
      <p>来自 {{ tracking.learnerCount }} 名学生的播放记录。{{ tracking.coverageAvailable === false
        ? '视频总时长未知，暂不计算区间覆盖率。' : '重复区间只计一次覆盖，观看时长包含重播。' }}</p>
      <dl class="metrics">
        <div><dt>总播放时长</dt><dd>{{ duration(tracking.totalWatchedSeconds) }}</dd></div>
        <div><dt>人均时长</dt><dd>{{ duration(tracking.averageWatchedSeconds) }}</dd></div>
        <div><dt>平均区间覆盖率</dt><dd>{{ tracking.coverageAvailable === false ? '—' : percent(tracking.averageCompletionRate) }}</dd></div>
      </dl>
      <template v-if="selected">
        <h4>{{ rows.length === 1 ? '片段统计' : '播放片段分布' }}</h4>
        <p v-if="rows.length > 1">颜色越深，数值越高。选择片段或使用方向键查看明细。</p>
        <div class="heatmap" role="group" aria-label="视频时间轴">
          <div class="labels" aria-hidden="true">
            <span v-for="metric in metrics" :key="metric.key">{{ metric.label }}</span>
          </div>
          <div class="segments">
            <button v-for="(row, index) in rows" :key="index" type="button"
              :aria-label="summary(row)" :aria-pressed="focused === index" :tabindex="focused === index ? 0 : -1"
              @keydown.left.prevent="move($event, -1)" @keydown.right.prevent="move($event, 1)"
              @focus="focused = index" @click="focused = index">
              <span v-for="m in metrics" :key="m.key" :style="{
                background: row[m.key] == null ? '#f2f4f6' : 'color-mix(in srgb, ' + m.color + ' ' + row[m.key] + '%, #edf2f4)',
              }" />
            </button>
          </div>
        </div>
        <div class="time-labels" v-if="rows.length > 1">
          <span>{{ rows[0]?.label.split('-')[0] }}</span>
          <span>{{ rows.at(-1)?.label.split('-').at(-1) }}</span>
        </div>
        <div class="segment-values" aria-live="polite">
          <b>{{ selected.label }}</b>
          <span v-for="m in metrics" :key="m.key">{{ m.label }} {{ percent(selected[m.key]) }}</span>
          <el-button v-if="canSeek && selected.startSecond != null" link type="primary"
            @click="emit('seek', selected.startSecond)">定位到片段</el-button>
        </div>
      </template>
      <p v-else>暂无可核实的片段明细，目前仅显示汇总。</p>
      <div class="frequent">
        <section v-for="group in visible" :key="group.label">
          <h4>{{ group.label }}</h4>
          <p v-if="!group.entries?.length">暂无记录</p>
          <p v-for="row in group.entries" :key="row.label">{{ row.label }} <b v-if="row.intensity != null">· {{ row.intensity }} 次</b></p>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.tracking { min-width: 0; font-size: 14px; color: var(--ink); line-height: 1.6 }
h3, h4 { margin: 0; font-size: 16px }
h4 { font-size: 14px }
p { margin: 5px 0 12px; color: var(--muted); font-size: 13px }
.metrics, .frequent { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px }
.metrics { border-block: 1px solid var(--line); padding-block: 12px; margin-bottom: 18px }
dt { color: var(--muted); font-size: 13px }
dd { margin: 4px 0 0; font-weight: 650; font-size: 16px; color: var(--blue) }
.heatmap { margin: 8px 0 5px; display: grid; grid-template-columns: 66px 1fr; align-items: center }
.labels, .segments button { display: grid; gap: 4px; line-height: 25px; font-size: 13px }
.segments { display: flex; align-items: stretch }
.segments button { padding: 0; background: none; border: 0; flex: 1; cursor: pointer; min-width: 0 }
.segments button:is(:focus-visible, [aria-pressed=true]) { outline: 2px solid var(--ink); outline-offset: 1px; z-index: 1 }
.segments span { height: 25px; border-radius: 3px; margin-inline: 1px }
.time-labels { display: flex; justify-content: space-between; margin-left: 66px; font-size: 12px; color: var(--muted) }
.segment-values { display: flex; align-items: center; flex-wrap: wrap; gap: 5px 12px; font-size: 13px; margin: 10px 0 18px }
.frequent { grid-template-columns: repeat(2, minmax(0, 1fr)) }
.frequent p { font-variant-numeric: tabular-nums; margin-block: 4px }
</style>
