<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  Box,
  Collection,
  ArrowDown,
  TrendCharts,
  ChatLineSquare,
  ArrowRight,
  VideoPlay,
  Moon,
  Sunny,
  VideoPause,
  DataAnalysis,
  Files,
  Finished,
  Grid,
  Histogram,
  Operation,
  Refresh,
  Connection,
  SetUp,
  Cpu,
  FullScreen,
  Plus,
  Minus,
  Aim,
  Close,
} from '@element-plus/icons-vue'
import type { Badges } from '../insight'
import { unitOrder, type Partition } from './units'
import { type Vertex } from './mesh'
import { parentLinks, route, routeBends } from './routes'
import SignalFlow from './SignalFlow.vue'
import { signalRoutes } from './signals'
import { traversalEdge, ripple, type Direction } from './ripple'
import { useLayerChoices } from './useLayerChoices'
import { useTraversal } from './useTraversal'
import { useMeshDrag } from './useMeshDrag'
import { useMeshUpdate } from './useMeshUpdate'
import { captionSize, namedLayout, unitSize } from './topicLabels'
import { useMeshViewport } from './useMeshViewport'
import { useGraphMotion } from './motion'
import { kind, type Index } from '../topology'
import type { GraphInsight } from '../../api/graphInsight'
const palette = [
  '#087e73',
  '#2671c3',
  '#6955c6',
  '#167e96',
  '#3563a8',
  '#ae6914',
  '#2b719d',
  '#08846e',
  '#087b6e',
  '#8054be',
  '#c26738',
  '#147f93',
  '#047853',
  '#12669a',
]
function symbol(title: string) {
  if (/机器学习/.test(title)) return TrendCharts
  if (/大模型|问答/.test(title)) return ChatLineSquare
  if (/运行|入门|环境/.test(title)) return Cpu
  if (/文本|容器/.test(title)) return Collection
  if (/迭代|循环/.test(title)) return Refresh
  if (/函数|模块/.test(title)) return SetUp
  if (/对象|测试/.test(title)) return Box
  if (/文件|异常/.test(title)) return Files
  if (/数组/.test(title)) return Operation
  if (/表格/.test(title)) return Grid
  if (/清洗|连接/.test(title)) return Connection
  if (/统计|聚合/.test(title)) return Histogram
  if (/图形|可视化/.test(title)) return DataAnalysis
  if (/项目/.test(title)) return Finished
  return Operation
}
const nightColors = [
  '#82e7bb',
  '#6cf0de',
  '#70c6fd',
  '#96efb8',
  '#7acef8',
  '#f5c881',
  '#67d5fa',
  '#42f6bb',
  '#5beacb',
  '#6fd3fa',
  '#efca8f',
  '#9eedc9',
]
const props = defineProps<{
  parts: Partition
  index: Index
  selected?: number
  badges?: Badges
  report?: GraphInsight
  wide: boolean
}>()
const emit = defineEmits<{
  enter: [root: number, node?: number]
  choose: [id: number]
  expand: []
  path: [target: number, start?: number]
}>()
const stage = ref<HTMLElement>()
const theme = defineModel<boolean>('night', { default: false })
const cursor = ref<number>()
const tabStop = computed(() => {
  const { points, nodes } = geometry.value
  if (cursor.value != null && points.has(cursor.value)) return cursor.value
  if (origin.value != null && points.has(origin.value)) return origin.value
  return nodes[0]?.id
})
function focusPoint(id: number) {
  if (stage.value?.querySelector(':focus-visible')) centerOn(id)
  cursor.value = id
  if (mode.value) seek(step.value)
}
function moveFocus(e: KeyboardEvent, point: Vertex) {
  const key = e.key
  if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(key)) return
  e.preventDefault()
  const horizontal = key === 'ArrowRight' || key === 'ArrowLeft'
  const sign = key === 'ArrowRight' || key === 'ArrowDown' ? 1 : -1
  let closest = Infinity,
    choice: number | undefined
  for (const p of geometry.value.nodes) {
    const dx = p.x - point.x,
      dy = p.y - point.y
    const forward = sign * (horizontal ? dx : dy)
    if (forward <= 0) continue
    const sideways = Math.abs(horizontal ? dy : dx)
    const score = Math.hypot(dx, dy) + 1.6 * sideways
    if (score < closest) {
      choice = p.id
      closest = score
    }
  }
  if (choice != null) stage.value?.querySelector<HTMLButtonElement>('[data-point="' + choice + '"]')?.focus({ preventScroll: true })
}
const locked = ref(false)
const mode = ref<Direction>()
const { moving, enabled, toggle } = useGraphMotion()
const origin = computed(() => props.selected)
const originNode = computed(() => props.index.byId.get(origin.value ?? 0))
const directory = computed(() => {
  const chapters = props.parts.units.filter(u => u.type === '单元')
  return new Map(chapters.map((u, i) => {
    const node = props.index.byId.get(u.id)
    const code = node?.sourceType === 'TEMPLATE' && node.nodeCode?.match(/^PU(\d+)$/)?.[1]
    return [u.id, {
      id: u.id, label: u.label, count: u.members.length - 1,
      number: code || String(i + 1).padStart(2, '0'),
      ai: code === '13' || code === '14',
    }]
  }))
})
const activeUnit = computed(() => {
  const u = props.parts.unitOf.get(origin.value ?? 0)
  return u && directory.value.get(u.id)
})
function jumpToUnit(event: Event) {
  const menu = event.target as HTMLSelectElement
  if (menu.value) choose(Number(menu.value))
  menu.value = ''
}
const trace = computed(() =>
  mode.value && origin.value != null
    ? ripple(props.index, props.parts, origin.value, mode.value, props.report)
    : undefined,
)
const { step, total, current, playing, seek, togglePlay } = useTraversal(trace, moving)
const { query, page, choices, ranges, pageSize, matched } = useLayerChoices(current, () => props.index)
const wave = computed(() => (trace.value?.issue ? undefined : trace.value))
const layout = computed<ReturnType<typeof namedLayout>>((previous) =>
  namedLayout(props.index, props.parts, previous, props.index.nodes.length > 300 ? origin.value : undefined),
)
const bends = computed(() => routeBends(layout.value))
const { added, notice, settled } = useMeshUpdate(() => props.index, layout, moving)
const { width, height, camera, worldStyle, grid, dragging, pointAt, zoom, wheel, down, move, release, suppressClick } =
  useMeshViewport(stage, moving, () => { if (playing.value) seek(step.value) })
const { geometry, grab, drag, release: dropUnit, wasDragged } = useMeshDrag(
  settled, computed(() => layout.value.width), moving, computed(() => camera.value.scale),
)
const focus = origin
const unitFocus = computed(() => locked.value && !mode.value && activeUnit.value?.id === origin.value
  ? activeUnit.value : undefined)
const order = computed(() => new Map(unitFocus.value
  ? unitOrder(props.index, unitFocus.value.id).map((id, i) => [id, i + 1] as const)
  : []))
const neighbours = computed(() => {
  const ids = new Set<number>()
  const id = origin.value
  if (id == null) return ids
  for (const e of props.index.incident.get(id) ?? []) {
    ids.add(e.sourceNodeId === id ? e.targetNodeId : e.sourceNodeId)
  }
  const parent = props.index.byId.get(id)?.parentId
  if (parent != null) ids.add(parent)
  for (const n of props.index.nodes) if (n.parentId === id) ids.add(n.id)
  return ids
})
const related = (id: number) => locked.value && neighbours.value.has(id)
function position(id?: number) {
  if (id == null) return
  return layout.value.points.get(id) ?? layout.value.hubs.find(h => h.unit.id === id)
}
function centerOn(id?: number, smooth = true, scale = camera.value.scale) {
  const p = position(id)
  if (p) pointAt(p, smooth, scale)
}
function locate(id: number, smooth = true) {
  mode.value = undefined
  locked.value = true
  cursor.value = id
  const unit = directory.value.get(id)
  if (unit) {
    const hub = position(id)
    if (!hub) return
    const children = layout.value.nodes.filter(n => n.group === id)
    // Frame this unit only. Keep all captions legible on a small screen.
    const dx = Math.max(95, ...children.map(n => Math.abs(n.x - hub.x) + captionSize(n.node.nodeName).width / 2 + 12))
    const dy = Math.max(50, ...children.map(n => Math.abs(n.y - hub.y) + (n.y > hub.y ? 56 : 24)))
    pointAt(hub, smooth, Math.max(0.84, Math.min(1, width.value / (2 * dx), height.value / (2 * dy))))
  } else centerOn(id, smooth)
}
function choose(id: number) {
  if (id === origin.value) locate(id)
  else emit('choose', id)
}
function resetView() {
  mode.value = undefined
  locked.value = false
  centerOn(origin.value, true, 1)
}
function clearFocus() {
  if (mode.value) return
  locked.value = false
}
function keyboard(e: KeyboardEvent) {
  if (e.key === 'Escape' && locked.value) {
    e.stopPropagation()
    clearFocus()
  } else if (e.key === '0') resetView()
  else if (e.key === '+' || e.key === '=') zoom(1.2)
  else if (e.key === '-') zoom(1 / 1.2)
  else return
  e.preventDefault()
}
watch(origin, (id, last) => {
  if (id == null) return
  if (last != null || directory.value.has(id)) locate(id, last != null)
  else centerOn(id, false)
}, { immediate: true })
watch([layout, origin], ([next, id], [previous, last]) => {
  // Follow local additions via selection. Remote revisions keep the current place in the map.
  if (id == null || id !== last || next === previous || !previous.points.has(id)) return
  const before = previous.points.get(id)!, after = next.points.get(id)
  if (!after || mode.value) return
  const c = camera.value
  const oldCenter = { x: (width.value / 2 - c.x) / c.scale, y: (height.value / 2 - c.y) / c.scale }
  pointAt({ x: oldCenter.x + after.x - before.x, y: oldCenter.y + after.y - before.y })
})
watch([wave, step], () => {
  if (!wave.value) return
  const points = current.value.map(position).filter(p => p != null)
  if (!points.length) return
  const xs = points.map(p => p.x), ys = points.map(p => p.y)
  const low = Math.min(...xs), high = Math.max(...xs), top = Math.min(...ys), bottom = Math.max(...ys)
  const scale = Math.min(1, width.value / (high - low + 180), height.value / (bottom - top + 130))
  if (scale >= 0.66) pointAt({ x: (low + high) / 2, y: (top + bottom) / 2 }, true, scale)
  else centerOn(wave.value.follow[step.value - 1] ?? current.value[0], true, 0.84)
}, { flush: 'post' })
const unitColor = computed(() => {
  const colors = theme.value ? nightColors : palette
  return new Map(layout.value.hubs.map((h, i) => [h.unit.id, colors[i % colors.length]]))
})
const peak = computed(() => new Set(current.value))
const revealed = computed(() => new Set(wave.value?.layers.slice(0, step.value + 1).flat() ?? []))
const litGroups = computed(() => new Set([...revealed.value].map((id) => props.parts.unitOf.get(id)?.id)))
const suggestion = computed(() => wave.value?.follow[step.value - 1])
const evidence = computed(() =>
  !props.report?.partialNotebook
    ? props.report?.nodes.find((row) => row.nodeId === suggestion.value)?.needsPractice
    : undefined,
)
const relationLimit = 900
const totalRelations = computed(() => props.index.edges.filter((e) => kind(e) !== 'CONTAINS').length)
const partial = computed(() => layout.value.omitted.size > 0 || connections.value.length < totalRelations.value)
const coverage = computed(() => '部分点线已折叠，已显示 ' + connections.value.length +
  ' / ' + totalRelations.value + ' 条关系（不含归属）')
const init = (direction: Direction | undefined) => {
  mode.value = direction
  if (!direction) resetView()
}
defineExpose({ init, locate, resetView })
function openChain(id: number) {
  if (origin.value == null) return
  if (mode.value === 'before') emit('path', origin.value, id)
  else emit('path', id, origin.value)
}
const connections = computed(() => {
  const { links } = geometry.value
  const from = focus.value
  const showWave = wave.value
  const paths = links.map(({ a, b, prior, id }) => {
    const one = a.id === from || b.id === from
    const phase = prior && showWave ? traversalEdge(showWave, a.id, b.id, step.value) : 'other'
    const front = phase === 'current'
    const internal = unitFocus.value && prior && a.group === unitFocus.value.id && b.group === a.group
    const hot = showWave ? phase !== 'other' : one || !!internal
    const span = Math.hypot(a.x - b.x, a.y - b.y)
    // Only an edge incident on the focus should run across distant units at full contrast.
    const far = Math.max(0, Math.min(1, (475 - span) / 250))
    let strength = (prior ? 0.46 : 0.26) * far
    if (locked.value) strength *= 0.22
    if (internal) strength = 0.48
    if (one) strength = locked.value ? (prior ? 0.88 : 0.64) : (prior ? 0.6 : 0.28) * far
    if (showWave) strength = front ? 1 : hot ? 0.56 : 0.06 * far
    const stroke =
      showWave && hot
        ? 'var(--fire)'
        : one && prior
          ? a.id === from
            ? 'var(--outgoing)'
            : 'var(--incoming)'
          : unitColor.value.get(a.group)
    const suggested = front && (a.id === suggestion.value || b.id === suggestion.value)
    return { a, b, id, prior, hot, front, stroke, strength, one, suggested }
  })
  return paths
    .sort((a, b) =>
      Number(b.suggested) - Number(a.suggested) ||
      Number(b.front) - Number(a.front) ||
      Number(b.hot) - Number(a.hot) ||
      Number(b.one) - Number(a.one) ||
      Number(b.prior) - Number(a.prior),
    )
    .slice(0, relationLimit)
    .map((p) => ({ ...p, curve: route(p.a, p.b, bends.value.get(p.id) ?? 0.12) }))
    .reverse()
})
const signals = computed(() => signalRoutes(connections.value.filter(p => p.strength > 0.16), focus.value, !!wave.value, mode.value === 'before'))
const spokes = computed(() => parentLinks(props.index, geometry.value))
const nextCount = computed(() => new Set(props.index.after.get(origin.value ?? 0)).size)
const preCount = computed(() => new Set(props.index.before.get(origin.value ?? 0)).size)
function dotStyle(p: Vertex) {
  const style = props.badges?.get(p.id)
  const current = focus.value === p.id
  const active = wave.value && peak.value.has(p.id)
  return {
    left: p.x + 'px',
    top: p.y + 'px',
    '--hue': style?.ink ?? unitColor.value.get(p.group),
    '--dot': (current ? 32 : order.value.has(p.id) ? 28 : active ? 26 : Math.round(11 + p.radius * 1.55)) + 'px',
    '--caption': captionSize(p.node.nodeName).width + 'px',
    opacity: current || active ? 1 : wave.value ? (revealed.value.has(p.id) ? 0.9 : 0.2) :
      locked.value ? (related(p.id) ? 1 : 0.25) : style?.muted ? 0.34 : 1,
  }
}
function grabUnit(event: PointerEvent, id: number) {
  if (event.pointerType === 'touch') return
  event.stopPropagation()
  grab(event, id)
}
</script>
<template>
  <section
    class="panorama"
    :class="{ dark: theme, moving, tracing: mode, back: mode === 'before' }"
    aria-label="课程全景"
  >
    <header>
      <div class="modes" role="group" aria-label="关系推演">
        <button type="button" :aria-pressed="!mode" @click="init(undefined)">
          <el-icon><Connection /></el-icon>关系网
        </button>
        <button
          type="button"
          :disabled="!preCount"
          :aria-pressed="mode === 'before'"
          @click="init('before')"
          :title="preCount ? '一层层查找当前知识点的先修' : '当前知识点没有直接先修'"
        >
          回溯先修
        </button>
        <button
          type="button"
          :disabled="!nextCount"
          :aria-pressed="mode === 'after'"
          @click="init('after')"
          :title="nextCount ? '如果这里卡住，会牵连哪些后续内容' : '当前知识点没有直接后续'"
        >
          推演影响
        </button>
      </div>
      <label class="directory" v-if="directory.size" :title="activeUnit ? '所在单元 · ' + activeUnit.label : '跳转到单元'">
        <span v-if="activeUnit">单元 {{ activeUnit.number }}</span>
        <strong>{{ activeUnit?.label || '单元目录' }}</strong>
        <el-icon><ArrowDown /></el-icon>
        <select aria-label="跳转到单元" @change="jumpToUnit">
          <option value="" disabled selected>单元目录 · {{ directory.size }} 个单元</option>
          <option v-for="u in directory.values()" :key="u.id" :value="u.id">
            {{ u.number }}　{{ u.label }} · {{ u.count }} 个知识点{{ u.ai ? ' · AI' : '' }}
          </option>
        </select>
      </label>
      <div class="tools">
        <button aria-label="缩小图谱" title="缩小" :disabled="camera.scale <= 0.5" @click="zoom(1 / 1.2)">
          <el-icon><Minus /></el-icon>
        </button>
        <button class="zoom-value" aria-label="恢复原始比例" title="恢复原始比例" @click="zoom(1 / camera.scale)">
          {{ Math.round(camera.scale * 100) }}%
        </button>
        <button aria-label="放大图谱" title="放大" :disabled="camera.scale >= 2" @click="zoom(1.2)">
          <el-icon><Plus /></el-icon>
        </button>
        <button aria-label="回到当前节点" title="回到当前节点并恢复比例" @click="resetView">
          <el-icon><Aim /></el-icon>
        </button>
        <button
          :aria-label="enabled ? '暂停图谱动效' : '开启图谱动效'"
          :title="enabled ? '暂停图谱动效' : '开启图谱动效'"
          @click="toggle"
        >
          <el-icon><VideoPause v-if="enabled" /><VideoPlay v-else /></el-icon>
        </button>
        <button
          :aria-label="theme ? '浅色画布' : '深色画布'"
          :title="theme ? '浅色画布' : '深色画布'"
          @click="theme = !theme"
        >
          <el-icon><Sunny v-if="theme" /><Moon v-else /></el-icon>
        </button>
        <button
          :aria-label="wide ? '退出大图' : '大图模式'"
          :title="wide ? '退出大图' : '大图模式'"
          @click="emit('expand')"
        >
          <el-icon><Close v-if="wide" /><FullScreen v-else /></el-icon>
        </button>
      </div>
    </header>
    <div
      ref="stage"
      class="stage"
      :class="{ dragging, focused: locked }"
      :style="grid"
      aria-label="拖动画布平移，滚轮缩放，点击知识点居中并高亮直接关联"
      @wheel.prevent="wheel"
      @pointerdown="down"
      @pointermove="move"
      @pointerup="release"
      @pointercancel="release"
      @lostpointercapture="release"
      @click.capture="suppressClick"
      @click="clearFocus"
      @keydown="keyboard"
    >
      <SignalFlow
        v-if="moving && signals.length"
        :paths="signals"
        :camera="camera"
        :width="width"
        :height="height"
        :dark="theme"
      />
      <div class="scene" :style="worldStyle">
        <svg class="threads" :width="layout.width" :height="geometry.height" aria-hidden="true">
          <path
            v-for="s in spokes"
            :key="'s' + s.id"
            :d="s.d"
            fill="none"
            :stroke="unitColor.get(s.group)"
            :opacity="mode ? 0.04 : s.id === focus ? 0.64 : s.parent === focus ? 0.38 : locked ? 0.07 : 0.18"
            :stroke-width="s.id === focus ? 1.8 : 1.15"
            stroke-dasharray="3 5"
          />
          <g v-for="p in connections" :key="'r' + p.id" :opacity="p.strength">
            <path
              fill="none"
              :d="p.curve.d"
              :stroke="p.stroke"
              :stroke-width="p.front || (locked && p.hot) ? 2 : p.prior ? 1.5 : 1.1"
              :stroke-dasharray="p.prior ? undefined : '4 5'"
            />
          </g>
        </svg>
        <button
          v-for="p in geometry.nodes"
          :key="p.id"
          type="button"
          class="leaf"
          :class="{ lit: focus === p.id, near: related(p.id), bright: wave && peak.has(p.id), joined: added.has(p.id) }"
          :style="dotStyle(p)"
          :aria-label="'定位' + p.node.nodeName"
          :aria-pressed="focus === p.id"
          :title="badges?.get(p.id)?.text"
          :tabindex="tabStop === p.id ? 0 : -1"
          :data-point="p.id"
          @keydown="moveFocus($event, p)"
          @focus="focusPoint(p.id)"
          @click.stop="choose(p.id)"
        >
          <i :class="{ numbered: order.has(p.id) }" aria-hidden="true">{{ order.get(p.id) }}</i>
          <b>{{ p.node.nodeName }}</b>
        </button>
        <button
          v-for="h in geometry.hubs.filter(item => item.unit.type === '单元')"
          :key="'unit' + h.unit.id"
          type="button"
          class="hub"
          :class="{
            chosen: origin === h.unit.id, near: related(h.unit.id),
            dim: mode ? !litGroups.has(h.unit.id) : locked && h.unit.id !== origin && !related(h.unit.id),
            joined: added.has(h.unit.id)
          }"
          :style="{
            left: h.x + 'px',
            top: h.y + 'px',
            '--hue': unitColor.get(h.unit.id),
            width: unitSize(h.unit.label).width + 'px',
            minHeight: unitSize(h.unit.label).height + 'px',
          }"
          :data-unit="h.unit.id"
          :aria-pressed="origin === h.unit.id"
          :aria-label="'定位单元' + h.unit.label"
          :title="h.unit.label + ' · 点击查看单元，拖动查看连线'"
          @focus="focusPoint(h.unit.id)"
          @pointerdown="grabUnit($event, h.unit.id)"
          @pointermove="drag"
          @pointerup="dropUnit"
          @pointercancel="dropUnit"
          @lostpointercapture="dropUnit"
          @click.stop="!wasDragged($event) && choose(h.unit.id)"
        >
          <el-icon><component :is="symbol(h.unit.label)" /></el-icon>
          <span>
            <small>单元 {{ directory.get(h.unit.id)?.number }} · {{ h.unit.members.length - 1 }} 个知识点</small>
            <b>{{ h.unit.label }}</b>
          </span>
        </button>
      </div>
    </div>
    <span v-if="notice" class="notice" role="status" :title="notice">{{ notice }}</span>
    <footer v-if="!mode">
      <div class="subject">
        <strong>{{ originNode?.nodeName }}</strong>
        <span v-if="activeUnit && activeUnit.id === origin">含 {{ activeUnit.count }} 个知识点</span>
        <template v-else>
          <span class="incoming">先修 {{ preCount }}</span>
          <span class="outgoing">后续 {{ nextCount }}</span>
        </template>
      </div>
      <span :class="{ explain: !partial && !order.size, sequence: order.size }">{{
        partial ? coverage : order.size ? '数字为单元内建议顺序' : locked ? '点击空白处取消高亮' : '拖动平移 · 滚轮缩放'
      }}</span>
      <button v-if="origin" class="action" @click="emit('enter', origin, origin)">
        进入主题 <el-icon><ArrowRight /></el-icon>
      </button>
    </footer>
    <footer class="player" v-else-if="trace">
      <span v-if="trace.issue" role="status">{{ trace.issue }}</span>
      <span v-else-if="!total">该点没有{{ mode === 'before' ? '先修' : '后续' }}关系</span>
      <template v-else>
        <div class="summary">
          <strong>{{ originNode?.nodeName }}</strong>
          <span
            >{{ mode === 'before' ? '先修' : '后续' }} {{ trace.depth.size - 1 }} 点 ·
            {{ trace.units }} 个主题</span
          >
          <span :class="{ explain: !partial }">{{ partial ? coverage : '按最少跳数分层，不代表学情' }}</span>
          <button class="action" @click="init(undefined)">结束推演</button>
        </div>
        <div class="controls">
          <button
            :disabled="!enabled || total < 2"
            :aria-label="playing ? '暂停推演' : '播放推演'"
            @click="togglePlay"
          >
            <el-icon><VideoPause v-if="playing" /><VideoPlay v-else /></el-icon>
          </button>
          <input
            aria-label="推演层数"
            type="range"
            min="1"
            :max="total"
            :value="step"
            @input="seek(Number(($event.target as HTMLInputElement).value))"
          />
          <b>{{ step }} / {{ total }} 层</b>
          <div v-if="current.length > pageSize" class="layer-filter" @focusin="seek(step)" @mouseenter="seek(step)">
            <input v-model="query" type="search" aria-label="筛选本层知识点" placeholder="名称或编号" />
            <select v-if="ranges.length > 1" v-model="page" aria-label="本层知识点范围">
              <option v-for="(range, i) in ranges" :key="i" :value="i">{{ range }}</option>
            </select>
            <span role="status">{{ matched.length }} / {{ current.length }} 点</span>
          </div>
          <div :key="step + ':' + page + ':' + query" class="examples" aria-label="本层知识点" @focusin="seek(step)" @mouseenter="seek(step)">
            <button
              v-for="id in choices"
              :key="id"
              :title="'查看与' + originNode?.nodeName + '之间的先修链'"
              @click="openChain(id)"
            >
              {{ index.byId.get(id)?.nodeName }}
              <small v-if="id === suggestion && evidence">复练 {{ evidence }} 人次</small>
              <el-icon><ArrowRight /></el-icon>
            </button>
            <span v-if="!choices.length">本层无匹配，请换个名称或编号</span>
          </div>
        </div>
      </template>
      <button v-if="!total || trace.issue" class="action" @click="init(undefined)">返回关系网</button>
    </footer>
  </section>
</template>
<style scoped src="./panorama.css"></style>
