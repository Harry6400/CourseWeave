<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import {
  Aim,
  Share,
  Moon,
  Sunny,
  VideoPause,
  VideoPlay,
  Position,
  Download,
  Minus,
  Plus,
  RefreshLeft,
  RefreshRight,
  Rank,
  FullScreen,
  Sort,
  SortUp,
  Operation,
  Close,
} from '@element-plus/icons-vue'
import { type Node, type Edge, code, tier, relations, kind } from './topology'
import type { Badges } from './insight'
import { lines, vector, edgeInk, dash, tones, nodeIcon } from './theme'
import { arrival, traversalEdge, type Ripple } from './atlas/ripple'
import { useGraphMotion } from './atlas/motion'
import { signals, starLimit, starLines } from './atlas/lessonStars'
import { useReflow } from './atlas/useReflow'
import { useViewport, maxZoom, minZoom } from './useViewport'

const props = defineProps<{
  nodes: Node[]
  edges: Edge[]
  active?: number
  graphVersion?: number
  focal?: number
  trace?: Ripple
  layer?: number
  storageKey: string
  wide: boolean
  readOnly: boolean
  lessonNetwork?: boolean
  embedded?: boolean
  badges?: Badges
}>()
const emit = defineEmits<{ choose: [id: number]; edit: [e: Edge]; expand: [] }>()
const { moving: animate, enabled, toggle } = useGraphMotion()
const supportsStars = computed(
  () =>
    props.lessonNetwork &&
    props.nodes.length >= 4 &&
    props.nodes.length <= starLimit &&
    props.edges.length <= 64,
)
const night = defineModel<boolean>('night', { default: false })
const cards = ref(false)
const stars = computed(() => !!supportsStars.value && !cards.value)
const signal = computed(() =>
  stars.value && !props.trace ? signals(props.nodes, props.edges, props.active) : undefined,
)
const replay = ref(0)
const canReplay = computed(() => animate.value && !!signal.value?.start.size && saved.value !== false)
const sequence = computed(() => [props.active, replay.value, props.layer, props.trace?.direction].join('-'))
function beat(id: number) {
  return props.trace
    ? props.trace.depth.get(id) === props.layer
      ? 1
      : undefined
    : signal.value?.land.get(id)
}
const host = ref<HTMLElement>()
const hover = ref<number>(),
  overLine = ref<number>()
const uid = useId().replaceAll(':', '')
const {
  compact,
  vertical,
  preferred,
  box,
  region,
  points,
  scale,
  size,
  offset,
  moving,
  saved,
  undo,
  redo,
  worldStyle,
  place,
  down,
  move,
  end,
  key,
  wheel,
  zoom,
  locate,
  history,
  arrange,
  fit,
  center,
} = useViewport(props, host, (id) => emit('choose', id), stars)
const stopReflow = useReflow(host, stars, animate, scale)
const placing = ref(false)
watch([() => props.active, () => props.nodes], () => {
  placing.value = false
  hover.value = undefined
})
function cancelPlacement(e: KeyboardEvent) {
  if (!placing.value) return
  placing.value = false
  e.stopPropagation()
}
function putHere(e: MouseEvent) {
  if (!placing.value || props.active == null) return
  place(props.active, e)
  placing.value = false
}
const links = computed(() =>
  stars.value
    ? starLines(props.edges, points.value)
    : lines(props.edges, points.value, vertical.value, box.value),
)
const names = computed(() => new Map(props.nodes.map((n) => [n.id, n.nodeName])))
const highlight = computed(() => hover.value ?? props.active)
const adjacent = computed(() => {
  const set = new Set([hover.value])
  if (hover.value != null)
    for (const e of props.edges) {
      if (e.sourceNodeId === hover.value) set.add(e.targetNodeId)
      if (e.targetNodeId === hover.value) set.add(e.sourceNodeId)
    }
  return set
})
function inLayer(id: number) {
  return (props.trace?.depth.get(id) ?? Infinity) <= (props.layer ?? 0)
}
function flows(e: Edge) {
  if (stars.value && !props.trace) return signal.value?.start.has(e.id)
  return props.trace ? arrival(props.trace, e.sourceNodeId, e.targetNodeId, props.layer ?? 0) : important(e)
}
function important(e: Edge) {
  if (props.trace)
    return (
      kind(e) === 'PREREQUISITE' &&
      traversalEdge(props.trace, e.sourceNodeId, e.targetNodeId, props.layer ?? 0) !== 'other'
    )
  return e.id === overLine.value || e.sourceNodeId === highlight.value || e.targetNodeId === highlight.value
}
function emphasis(e: Edge, type: string) {
  if (e.id === overLine.value) return 1
  if (props.trace) return important(e) ? 1 : 0.16
  if (hover.value != null) return important(e) ? 1 : 0.18
  if (props.focal != null && type === 'CONTAINS')
    return props.active !== props.focal && important(e) ? 0.82 : 0.34
  if (stars.value) return important(e) ? 1 : type === 'RELATED' ? 0.42 : 0.68
  return important(e) ? 1 : 0.76
}
const mapBox = computed(() => {
  const r = region.value
  const w = Math.max(r.width, r.height * 1.7) * 1.1
  return { x: r.x + (r.width - w) / 2, y: r.y + (r.height - w / 1.7) / 2, w, h: w / 1.7 }
})
function mapPan(event: MouseEvent) {
  const rect = (event.currentTarget as SVGElement).getBoundingClientRect()
  const r = mapBox.value
  center({
    x: r.x + ((event.clientX - rect.left) * r.w) / rect.width,
    y: r.y + ((event.clientY - rect.top) * r.h) / rect.height,
  })
}
function download() {
  const file = URL.createObjectURL(
    new Blob([vector(props.nodes, props.edges, points.value, vertical.value, box.value, stars.value)], {
      type: 'image/svg+xml;charset=utf-8',
    }),
  )
  const a = document.createElement('a')
  a.href = file
  a.download = (props.readOnly ? '模板预览' : 'Python知识图谱') + '.svg'
  a.click()
  setTimeout(() => URL.revokeObjectURL(file), 1200)
}
function markFocus(id: number) {
  const p = points.value.get(id)
  if (!p) return
  const x = p.x * scale.value + offset.value.x,
    y = p.y * scale.value + offset.value.y
  if (x < 64 || x > size.value.width - 64 || y < 36 || y > size.value.height - 66) locate(id)
}
function scroll(e: WheelEvent) {
  // Preserve page scrolling in stacked layouts. Ctrl+wheel and the zoom buttons always work.
  if (!props.wide && !e.ctrlKey && !e.metaKey && window.matchMedia?.('(max-width: 1010px)').matches) return
  e.preventDefault()
  wheel(e)
}
defineExpose({ locate, fit, download })
</script>
<template>
  <div
    class="graph-surface"
    :style="stars ? { '--rows': Math.ceil(nodes.length / 3) } : undefined"
    :class="{
      stars,
      night: stars && night,
      still: !animate,
      backwards: trace?.direction === 'before',
      compact,
      portrait: vertical && !compact,
      expanded: wide,
    }"
    @keydown.esc="cancelPlacement"
    @pointerdown.capture="stopReflow"
  >
    <div
      ref="host"
      class="plane"
      tabindex="0"
      role="region"
      aria-label="知识图谱画布，方向键平移，加减号缩放，0 适应画布，聚焦节点后按 Shift 和方向键移动"
      :class="{ dragging: moving != null, placing }"
      @wheel="scroll"
      @pointerdown="!placing && down($event)"
      @click.self="putHere"
      @pointermove="move"
      @pointerup="end($event)"
      @pointercancel="end($event, true)"
      @keydown.self="key($event)"
    >
      <div class="world" :style="worldStyle">
        <svg class="links" width="1" height="1" aria-hidden="true">
          <defs>
            <marker
              v-for="(color, type) in edgeInk"
              :id="uid + type"
              :key="type"
              viewBox="0 0 7 7"
              markerWidth="5.5"
              markerHeight="5.5"
              refX="6"
              refY="3.5"
              orient="auto"
            >
              <path d="M0 0L7 3.5L0 7Z" :fill="color" />
            </marker>
          </defs>
          <g v-for="{ e, d, type } in links" :key="e.id" :data-relation="type" :opacity="emphasis(e, type)">
            <path
              :d="d"
              fill="none"
              :class="{ lit: stars && type === 'PREREQUISITE' && important(e) }"
              :stroke="edgeInk[type] || '#8399a8'"
              :stroke-width="
                important(e) && emphasis(e, type) > 0.7 ? 2.25 : type === 'CONTAINS' ? 1.45 : 1.75
              "
              :stroke-dasharray="dash(type)"
              :marker-end="type === 'RELATED' ? undefined : 'url(#' + uid + type + ')'"
            />
            <path
              v-if="animate && type === 'PREREQUISITE' && (stars ? !trace : flows(e))"
              :d="d"
              fill="none"
              :stroke="stars && night ? '#aeffed' : '#0d8b79'"
              stroke-width="4"
              stroke-linecap="round"
              pathLength="100"
              stroke-dasharray="3 97"
              pointer-events="none"
              class="flow-dot"
              :style="stars ? { '--phase': (Math.abs(e.id) % 13) * -0.23 + 's' } : undefined"
            />
            <g
              v-if="animate && stars && type === 'PREREQUISITE' && flows(e)"
              :key="sequence"
              class="signal"
              :style="{ '--beat': signal?.start.get(e.id) ?? 0 }"
            >
              <path
                :d="d"
                pathLength="100"
                fill="none"
                stroke="#20b49d"
                stroke-width="5"
                stroke-linecap="round"
                stroke-dasharray="16 100"
              />
              <g :style="{ offsetPath: 'path(\'' + d + '\')' }">
                <circle r="8" fill="#14c1a3" opacity=".25" />
                <circle r="4" fill="#098579" stroke="white" stroke-width="1.5" />
              </g>
            </g>
            <path
              class="hit"
              :class="{ edit: !readOnly }"
              :d="d"
              stroke="transparent"
              stroke-width="15"
              fill="none"
              @pointerdown.stop
              @mouseenter="overLine = e.id"
              @mouseleave="overLine = undefined"
              @click.stop="!readOnly && emit('edit', e)"
            >
              <title>
                {{ names.get(e.sourceNodeId) }} · {{ relations[type] }} · {{ names.get(e.targetNodeId) }}
              </title>
            </path>
          </g>
        </svg>
        <button
          v-for="node in nodes"
          :key="node.id"
          class="point"
          :data-motion-id="supportsStars ? node.id : undefined"
          :aria-pressed="node.id === active"
          :style="{
            left: points.get(node.id)?.x + 'px',
            top: points.get(node.id)?.y + 'px',
            width: box.w + 'px',
            height: box.h + 'px',
            '--soft': badges?.get(node.id)?.soft ?? tones[tier(node)].soft,
            '--ink': badges?.get(node.id)?.ink ?? tones[tier(node)].ink,
          }"
          :class="{
            current: node.id === active,
            measured: !!badges,
            reached: trace && trace.depth.get(node.id) === layer,
            subdued: trace
              ? !inLayer(node.id)
              : hover != null
                ? !adjacent.has(node.id)
                : badges?.get(node.id)?.muted && node.id !== active,
            moving: moving === node.id,
          }"
          :title="[node.nodeName, badges?.get(node.id)?.text, node.description].filter(Boolean).join(' · ')"
          @pointerdown.stop="down($event, node.id)"
          @mouseenter="hover = node.id"
          @mouseleave="hover = undefined"
          @focus="markFocus(node.id)"
          @keydown="key($event, node.id)"
          @click="!$event.detail && emit('choose', node.id)"
        >
          <i
            v-if="stars && animate && beat(node.id) != null"
            :key="sequence"
            class="landing"
            :style="{ '--beat': beat(node.id) }"
            aria-hidden="true"
          ></i>
          <span
            ><svg
              width="19"
              height="19"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path :d="nodeIcon(node)" /></svg
          ></span>
          <div>
            <b :class="{ long: node.nodeName.length > (vertical ? 4 : 5) }">{{ node.nodeName }}</b
            ><small v-if="badges">{{ badges.get(node.id)?.text ?? '未确认' }}</small>
            <small v-else>{{ node.difficulty || '基础' }}<i />{{ code(node) }}</small>
          </div>
        </button>
      </div>
    </div>
    <div v-if="supportsStars" class="modes float" role="group" aria-label="图谱显示与动效">
      <button :aria-pressed="stars" class="view" @click="cards = false">
        <el-icon><Share /></el-icon>关系网
      </button>
      <button :aria-pressed="cards" class="view" @click="cards = true">卡片</button>
      <i />
      <button
        v-if="stars"
        type="button"
        :aria-label="night ? '浅色画布' : '深色画布'"
        :title="night ? '浅色画布' : '深色画布'"
        @click="night = !night"
      >
        <el-icon><Sunny v-if="night" /><Moon v-else /></el-icon>
      </button>
      <button
        type="button"
        :title="enabled ? '关闭动效' : '开启动效'"
        :aria-label="enabled ? '关闭动效' : '开启动效'"
        @click="toggle"
      >
        <el-icon><VideoPause v-if="enabled" /><VideoPlay v-else /></el-icon>
      </button>
    </div>
    <div class="tools float">
      <button title="撤销位置调整" :disabled="!undo.length" @click="history(true)">
        <el-icon><RefreshLeft /></el-icon>
      </button>
      <button title="重做位置调整" :disabled="!redo.length" @click="history(false)">
        <el-icon><RefreshRight /></el-icon>
      </button>
      <i />
      <button
        v-if="!embedded"
        :disabled="active == null"
        :aria-pressed="placing"
        title="点击定位所选知识点"
        @click="placing = !placing"
      >
        <el-icon><Position /></el-icon>
      </button>
      <el-popover v-if="!embedded" width="205" placement="bottom-end" trigger="click">
        <template #reference>
          <button title="布局方向" aria-label="布局方向" class="orientation">
            <el-icon><Operation /></el-icon><span>布局</span>
          </button>
        </template>
        <div class="directions" role="group" aria-label="切换布局方向">
          <button :aria-pressed="preferred === 'auto'" @click="preferred = 'auto'">
            <el-icon><Aim /></el-icon>自动适应宽度
          </button>
          <button :aria-pressed="preferred === 'horizontal'" @click="preferred = 'horizontal'">
            <el-icon><Sort class="horizontal" /></el-icon>横向大卡片
          </button>
          <button :aria-pressed="preferred === 'vertical'" @click="preferred = 'vertical'">
            <el-icon><SortUp /></el-icon>纵向紧凑排列
          </button>
        </div>
      </el-popover>
      <button title="自动排列" @click="arrange">
        <el-icon><Rank /></el-icon>
      </button>
      <button
        v-if="!embedded"
        :title="badges ? '导出图谱结构，不含班级数据' : '导出当前图谱为 SVG'"
        @click="download"
      >
        <el-icon><Download /></el-icon>
      </button>
      <button v-if="!embedded" :title="wide ? '退出大图' : '大图模式'" @click="emit('expand')">
        <el-icon><Close v-if="wide" /><FullScreen v-else /></el-icon>
      </button>
    </div>
    <button v-if="placing" class="placement" @click="placing = false">点空白处放置 · 取消</button>
    <div class="zoom float">
      <button title="缩小" :disabled="scale <= minZoom" @click="zoom(1 / 1.2)">
        <el-icon><Minus /></el-icon>
      </button>
      <button class="percent" title="恢复 100%" @click="zoom(1 / scale)">
        {{ Math.round(scale * 100) }}%
      </button>
      <button title="放大" :disabled="scale >= maxZoom" @click="zoom(1.2)">
        <el-icon><Plus /></el-icon>
      </button>
      <i /><button title="适应画布" aria-label="适应画布" @click="fit()">
        <el-icon><Aim /></el-icon>
      </button>
    </div>
    <svg
      v-if="region.width * scale > size.width || region.height * scale > size.height"
      class="mini"
      @click="mapPan"
      :viewBox="[mapBox.x, mapBox.y, mapBox.w, mapBox.h].join(' ')"
      role="img"
      aria-label="缩略图，点击平移"
    >
      <rect
        v-for="n in nodes"
        :key="n.id"
        :x="points.get(n.id)!.x - box.w / 2"
        :y="points.get(n.id)!.y - box.h / 2"
        :width="box.w"
        :height="box.h"
        rx="12"
        :fill="n.id === active ? '#08746c' : (badges?.get(n.id)?.ink ?? '#b5c5d4')"
      />
      <rect
        :x="-offset.x / scale"
        :y="-offset.y / scale"
        :width="size.width / scale"
        :height="size.height / scale"
        fill="#229c9420"
        stroke="#18978d"
        vector-effect="non-scaling-stroke"
      />
    </svg>
    <button
      v-else-if="active != null && scale < 0.8 && !canReplay"
      class="readable"
      @click="locate(active)"
    >
      放大所选点
    </button>
    <small v-else-if="saved != null && !canReplay" role="status" class="hint">{{
      saved ? '位置已保存在本机' : '浏览器未允许保存位置'
    }}</small>
    <small v-else-if="!canReplay" class="hint">拖动画布平移 · 滚轮缩放</small>
    <button
      v-if="canReplay"
      class="replay"
      aria-label="重播先修路径"
      title="先汇入直接先修，再展示最多三层后续。完整范围可点推演影响。"
      @click="replay++"
    >
      <el-icon><VideoPlay /></el-icon><span>重播先修路径</span>
    </button>
  </div>
</template>
<style scoped>
.graph-surface {
  container-type: inline-size;
  position: relative;
  min-width: 0;
  min-height: 300px;
  overflow: hidden;
  background-color: #f6f9fb;
  background-image: radial-gradient(#d6e3e7 0.85px, transparent 1px);
  background-size: 17px 17px;
}
.plane {
  position: absolute;
  inset: 0;
  overflow: clip;
  cursor: grab;
  touch-action: none;
  user-select: none;
}
.plane.placing {
  cursor: crosshair;
}
.placing .world,
.placing .hit {
  pointer-events: none;
}
.placement {
  position: absolute;
  top: 60px;
  right: 14px;
  border: 0;
  border-radius: 12px;
  padding: 6px 12px;
  font-size: 13px;
  color: white;
  background: #10776c;
}
.float button[aria-pressed='true'] {
  background: #d4f5ef;
  color: #116d63;
}
.world {
  transform-origin: 0 0;
  position: absolute;
  top: 0;
  left: 0;
}
.links {
  position: absolute;
  overflow: visible;
  pointer-events: none;
}
.hit {
  pointer-events: stroke;
}
.hit.edit {
  cursor: pointer;
}
.point {
  position: absolute;
  transform: translate(-50%, -50%);
  display: flex;
  gap: 9px;
  padding: 0 10px;
  align-items: center;
  text-align: left;
  border: 1.3px solid #d2dde3;
  border-radius: 12px;
  background: #fff;
  color: #1c3443;
  box-shadow:
    0 3px 6px #2138520d,
    0 1px 2px #3750680a;
  line-height: 1.3;
  transition:
    box-shadow 0.14s,
    opacity 0.16s,
    border-color 0.15s;
}
.point > span {
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: var(--soft);
  color: var(--ink);
  width: 32px;
  height: 32px;
  flex-shrink: 0;
}
.point div {
  min-width: 0;
}
.point b,
.point small {
  display: block;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.point b {
  font-weight: 650;
  font-size: 15px;
}
.point b.long {
  font-size: 13px;
}
.point small {
  font-size: 11.5px;
  margin-top: 3px;
  color: #637789;
  letter-spacing: 0.3px;
}
.point small i {
  display: inline-block;
  margin: 0 6px 2px;
  border-radius: 50%;
  background: currentColor;
  width: 2px;
  height: 2px;
}
.point:hover,
.point:focus-visible {
  z-index: 2;
  border-color: var(--ink);
  box-shadow: 0 4px 12px #173b561f;
}
.point.current {
  background: linear-gradient(120deg, #11776c, #098779);
  color: white;
  box-shadow:
    0 0 0 5px #39ae9d2b,
    0 5px 12px #126e6640;
  border-color: #057265;
  z-index: 1;
}
.point.current > span {
  background: #ffffff26;
  color: white;
}
.point.current small {
  color: #e0fffb;
}
.point.measured {
  background: #fff;
  border-color: color-mix(in srgb, var(--ink) 36%, white);
  color: #1c3443;
}
.point.measured.current {
  background: linear-gradient(135deg, #fff, var(--soft));
  border-color: var(--ink);
  box-shadow:
    0 0 0 4px var(--soft),
    0 5px 14px #1d485026;
}
.point.measured.current > span {
  color: var(--ink);
  background: var(--soft);
}
.point.measured small {
  color: var(--ink);
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.subdued {
  opacity: 0.48;
}
.dragging,
.dragging .point {
  cursor: grabbing;
}
.dragging .point {
  pointer-events: none;
}
.point.moving {
  z-index: 3;
}
.float {
  position: absolute;
  display: flex;
  padding: 3px;
  align-items: center;
  gap: 1px;
  border: 1px solid #dfe8ed;
  background: white;
  border-radius: 9px;
  box-shadow: 0 2px 6px #20344b0a;
}
.tools {
  top: 14px;
  right: 14px;
}
.zoom {
  bottom: 15px;
  left: 15px;
}
.float button {
  background: none;
  display: grid;
  place-items: center;
  width: 29px;
  height: 28px;
  color: #405a6a;
  border: 0;
  border-radius: 6px;
  font-size: 16px;
  padding: 0;
}
.float button:hover:not(:disabled) {
  background: #eaf7f4;
  color: #107d71;
}
.float button:disabled {
  opacity: 0.32;
  cursor: default;
}
.float .percent {
  font-size: 12px;
  width: 43px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.float i:not(.el-icon) {
  height: 14px;
  width: 1px;
  background: #e0e7ee;
  margin: 0 3px;
}
.hint {
  position: absolute;
  bottom: 22px;
  right: 18px;
  pointer-events: none;
  color: #657b8b;
  font-size: 12px;
}
.mini {
  position: absolute;
  bottom: 14px;
  right: 14px;
  border-radius: 8px;
  background: #ffffffef;
  border: 1px solid #dce6eb;
  width: min(132px, 32%);
  aspect-ratio: 1.7;
  cursor: crosshair;
}
.portrait .point {
  padding: 0 6px;
  gap: 6px;
  border-radius: 10px;
}
.portrait .point > span {
  width: 24px;
  height: 24px;
  border-radius: 7px;
}
.portrait .point svg {
  width: 16px;
  height: 16px;
}
.portrait .point b {
  font-size: 14px;
}
.portrait .point small {
  font-size: 11px;
  letter-spacing: 0;
}
.float button.orientation {
  display: flex;
  justify-content: center;
  gap: 4px;
  width: 60px;
}
.orientation span {
  font-size: 12px;
}
.directions {
  display: grid;
  gap: 4px;
}
.directions button {
  display: flex;
  align-items: center;
  gap: 8px;
  text-align: left;
  border: 0;
  padding: 9px;
  background: white;
  border-radius: 7px;
  color: #294556;
  font-size: 14px;
}
.directions button:hover,
.directions button[aria-pressed='true'] {
  color: #0a675f;
  background: #e8f7f3;
}
.horizontal {
  transform: rotate(90deg);
}
.point:focus-visible,
.float button:focus-visible {
  outline: 3px solid #136f62;
  outline-offset: 3px;
}
@container (max-width:450px) {
  .float button.orientation {
    width: 29px;
  }
  .orientation span {
    display: none;
  }
  .hint {
    display: none;
  }
}
@media (max-width: 1010px) {
  .graph-surface:not(.expanded) .plane {
    touch-action: pan-y;
  }
  .point {
    touch-action: none;
  }
}
.compact .point {
  padding: 0 4px;
  gap: 3px;
}
.compact .point > span {
  width: 3px;
  height: 25px;
  border-radius: 4px;
  background: var(--ink);
}
.compact .point.measured > span {
  background: var(--ink);
}
.compact .point.current:not(.measured) > span {
  background: #b8ebe4;
}
.compact .point svg {
  display: none;
}
.compact .point b {
  font-size: 13px;
}
.compact .point small {
  font-size: 11px;
  letter-spacing: 0;
}
.compact .mini {
  max-height: 46px;
  max-width: 72px;
}
.compact .tools {
  right: 9px;
  top: 9px;
}
.compact .zoom {
  left: 9px;
  bottom: 9px;
}
@media (max-width: 820px) {
  .hint {
    display: none;
  }
}
@media (prefers-reduced-motion: reduce) {
  .point {
    transition: none;
  }
}
.readable {
  position: absolute;
  bottom: 15px;
  right: 14px;
  border-radius: 7px;
  background: white;
  border: 1px solid #c9e1db;
  cursor: pointer;
  color: #0d7266;
  font-size: 13px;
  padding: 8px;
}
.point b.long {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  white-space: normal;
  text-wrap: balance;
  overflow-wrap: anywhere;
  line-height: 1.18;
  font-size: 13px;
}
.point b.long + small {
  font-size: 10.5px;
  margin-top: 1px;
}
.compact .point b.long {
  font-size: 12px;
}
@container (max-width:360px) {
  .readable {
    font-size: 12px;
    padding: 6px 3px;
  }
}
.point.reached {
  outline: 3px solid #168978;
  outline-offset: 3px;
}
.flow-dot {
  animation: pass 1.95s linear 2;
  animation-fill-mode: forwards;
}
.stars .flow-dot {
  animation: pass 3.2s linear var(--phase) infinite;
  stroke-width: 3;
  stroke-dasharray: 1 99;
}
.backwards .flow-dot,
.backwards .signal path,
.backwards .signal g {
  animation-direction: reverse;
}
@keyframes pass {
  0% {
    stroke-dashoffset: 0;
    opacity: 0;
  }
  12%,
  85% {
    opacity: 1;
  }
  100% {
    stroke-dashoffset: -100;
    opacity: 0;
  }
}
</style>
<style src="./atlas/constellation.css" scoped></style>
