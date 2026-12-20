<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowRight, Connection, Refresh, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import type { GraphInsight } from '../api/graphInsight'
import type { Index } from '../graph/topology'
import { actionRoute } from '../flow/actionRoute'
import type { Brief, Focus } from './classFocus'
import { useReflow } from '../graph/atlas/useReflow'
import { useGraphMotion } from '../graph/atlas/motion'
import { branches } from './lessonFlow'

const props = defineProps<{
  brief: Brief
  index: Index
  focus: Focus
  report: GraphInsight
  via?: number
}>()
const emit = defineEmits<{ select: [id: number] }>()
const flow = ref<HTMLElement>()
const { enabled, moving, toggle } = useGraphMotion()
useReflow(flow, () => props.focus.node.id, moving)
const offsets = ref([0, 0])
const highlight = ref<number>()
watch(
  () => props.focus,
  () => {
    offsets.value = [0, 0]
    highlight.value = undefined
  },
)
const groups = computed(() => branches(props.index, props.focus, props.brief, props.via))
const visible = computed(() =>
  groups.value.map((group, side) => {
    const visibleItems = group.items.slice(offsets.value[side], offsets.value[side] + 3)
    return visibleItems.map((item, i) => {
      const y = 50 + (i - (visibleItems.length - 1) / 2) * 32
      // These coordinates match the percentage widths and centres of the HTML buttons.
      const line = side ? `M50 50 C68 50 66 ${y} 74 ${y}` : `M26 ${y} C34 ${y} 32 50 50 50`
      return { item, line, y }
    })
  }),
)
function cycle(side: number) {
  offsets.value[side] =
    offsets.value[side] + 3 >= groups.value[side].items.length ? 0 : offsets.value[side] + 3
}
</script>

<template>
  <div class="network" :class="{ still: !moving }" aria-label="当前点的先修与后续">
    <div class="network-head">
      <strong
        ><el-icon><Connection /></el-icon> 知识路径</strong
      >
      <button
        type="button"
        class="motion-toggle"
        :aria-label="enabled ? '关闭动效' : '开启动效'"
        :title="enabled ? '关闭动效' : '开启动效'"
        @click="toggle"
      >
        <el-icon><VideoPause v-if="enabled" /><VideoPlay v-else /></el-icon>
      </button>
      <RouterLink :to="actionRoute(report, focus.node.id, 'graph')">
        班级图谱 <el-icon><ArrowRight /></el-icon>
      </RouterLink>
    </div>
    <div class="rank">
      <div v-for="(group, side) in groups" :key="side">
        {{ group.label }} · {{ group.items.length }}
        <button
          v-if="group.items.length > 3"
          type="button"
          :aria-label="'切换' + group.label + '，第' + (offsets[side] / 3 + 1) + '组'"
          :title="'切换' + group.label"
          @click="cycle(side)"
        >
          <el-icon><Refresh /></el-icon>
        </button>
      </div>
    </div>
    <div ref="flow" class="flow" @mouseleave="highlight = undefined">
      <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
        <g v-for="(side, i) in visible" :key="i" :class="{ next: i }">
          <g
            v-for="point in side"
            :key="point.item.node.id + ':' + focus.node.id"
            :class="{
              lit: highlight === point.item.node.id,
              dim: highlight && highlight !== point.item.node.id,
            }"
          >
            <path :d="point.line" class="wire" />
            <path v-if="moving" :d="point.line" pathLength="100" class="pulse" />
          </g>
        </g>
      </svg>
      <div class="orbit" aria-hidden="true" :key="focus.node.id">
        <svg viewBox="-80 -80 160 160">
          <circle r="72" stroke-dasharray="1 5.28" stroke-width="3" />
          <circle r="64" />
          <g class="dial">
            <circle r="64" stroke-dasharray="44 17 5 135" stroke-width="2.5" />
            <circle cx="-64" r="4" fill="#189b90" stroke="#fff" stroke-width="1.5" />
            <circle cx="64" r="4" fill="#e9a651" stroke="#fff" stroke-width="1.5" />
          </g>
          <circle r="55" stroke-width="6" stroke-opacity=".28" />
        </svg>
      </div>
      <div v-for="(side, i) in visible" :key="i" class="side" :class="{ next: i }">
        <span v-if="!side.length">暂无连线</span>
        <button
          v-for="{ item, y } in side"
          :key="item.node.id"
          :data-motion-id="item.node.id"
          type="button"
          :style="{ top: y + '%' }"
          :title="item.node.nodeName + ' · ' + item.type"
          :class="{ linked: item.node.id === via, practice: item.record.needsPractice > 0 }"
          @focus="highlight = item.node.id"
          @blur="highlight = undefined"
          @mouseenter="highlight = item.node.id"
          @click="emit('select', item.node.id)"
        >
          {{ item.node.nodeName }}
        </button>
      </div>
      <RouterLink
        class="center"
        :data-motion-id="focus.node.id"
        :to="actionRoute(report, focus.node.id, 'graph')"
        :title="'在图谱中查看' + focus.node.nodeName"
      >
        <strong>{{ focus.node.nodeName }}</strong>
        <small>{{ focus.reach == null ? '后续待核对' : '后续 ' + focus.reach + ' 点' }}</small>
      </RouterLink>
    </div>
    <div class="choose">
      <select
        aria-label="切换备课知识点"
        :value="focus.node.id"
        @change="emit('select', Number(($event.target as HTMLSelectElement).value))"
      >
        <option v-for="row in brief.rows" :value="row.node.id" :key="row.node.id">
          {{ row.type }} · {{ row.node.nodeName }} · {{ row.node.nodeCode || '#' + row.node.id }}
        </option>
      </select>
      <small>图谱 V{{ report.graphVersion }}</small>
    </div>
  </div>
</template>

<style scoped>
.network {
  --teal: #147b75;
  border: 1px solid #dce7fc;
  border-radius: 14px;
  padding: 12px 16px;
  background:
    radial-gradient(ellipse at 50% 48%, #cadaff8a, transparent 55%),
    radial-gradient(#7caaad2b 0.85px, transparent 1px) 0 0/16px 16px,
    linear-gradient(110deg, var(--soft), var(--wash));
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  container-type: inline-size;
  font-size: 13px;
}
a,
button,
select {
  cursor: pointer;
  color: var(--teal);
  font: inherit;
  text-decoration: none;
}
button {
  padding: 0;
  border: 0;
  background: none;
}
a:focus-visible,
button:focus-visible,
select:focus-visible {
  outline: 3px solid var(--blue);
  outline-offset: 2px;
}
.network-head,
.network-head strong,
.network-head a,
.choose,
.rank,
.rank div,
.rank button {
  display: flex;
  align-items: center;
  gap: 5px;
}
.network-head,
.choose,
.rank {
  justify-content: space-between;
}
.network-head strong {
  color: var(--blue);
}
.network-head strong i {
  font-size: 17px;
  color: var(--teal);
}
.network-head a:hover {
  text-decoration: underline;
}
.rank,
small {
  font-size: 12px;
  color: var(--muted);
}
.rank {
  height: 26px;
  margin-top: 2px;
}
.rank div {
  justify-content: center;
  min-width: 26%;
  white-space: nowrap;
  gap: 2px;
}
.rank button {
  width: 24px;
  height: 24px;
  justify-content: center;
  font-size: 14px;
}
.rank button:hover {
  border-radius: 6px;
  background: #dce7fc;
}
.flow {
  position: relative;
  min-height: 140px;
  flex: 1;
}
.flow > svg {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.flow path {
  fill: none;
  stroke-linecap: round;
  vector-effect: non-scaling-stroke;
}
.flow g {
  color: var(--teal);
}
.flow .next,
.next g {
  color: var(--blue);
}
.wire {
  stroke: currentColor;
  stroke-width: 1.7;
  opacity: 0.43;
}
.pulse {
  stroke: currentColor;
  stroke-dasharray: 12 100;
  stroke-dashoffset: -45;
  stroke-width: 3.6px;
}
.dim {
  opacity: 0.28;
}
.lit .wire {
  opacity: 0.85;
}
.side {
  position: absolute;
  top: 0;
  left: 0;
  bottom: 0;
  width: 26%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--muted);
}
.side.next {
  left: auto;
  right: 0;
}
.side button {
  position: absolute;
  left: 0;
  transform: translateY(-50%);
  width: 100%;
  padding: 5px 6px;
  line-height: 20px;
  color: var(--blue);
  border-radius: 9px;
  background: white;
  box-shadow: 0 2px 5px #12393809;
  border: 1px solid #b8ccf5;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.side.next button {
  border-color: var(--line);
  color: #394968;
}
.side button.linked {
  background: var(--soft);
  border-color: #486fd0;
}
.side button.practice {
  background: #fff4e8;
  border-color: #f0c198;
  color: #884512;
}
.side button:hover {
  background: var(--soft);
  border-color: var(--teal);
}
.center {
  position: absolute;
  top: 50%;
  left: 50%;
  width: min(29cqw, 100px);
  aspect-ratio: 1;
  place-content: center;
  transform: translate(-50%, -50%);
  display: grid;
  justify-items: center;
  gap: 5px;
  background: radial-gradient(circle at 29% 10%, var(--blue) 0%, var(--blue) 50%, var(--blue-dark) 95%);
  border: 1px solid #fff;
  border-radius: 50%;
  color: white;
  padding: 4px;
  box-shadow:
    0 0 0 5px #4db4aa1a,
    0 5px 20px #176e6d26;
}
.center:hover {
  box-shadow:
    0 0 0 8px #4db4aa33,
    0 5px 20px #176e6d26;
}
.center strong {
  min-width: 0;
  max-width: 100%;
  text-align: center;
  overflow-wrap: anywhere;
  font-size: 15px;
  line-height: 1.35;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.center small {
  color: #dce7fc;
  font-variant-numeric: tabular-nums;
}
.choose {
  margin-top: 6px;
}
select {
  width: min(75%, 295px);
  padding: 6px 9px;
  border: 1px solid #b8ccf5;
  border-radius: 7px;
  background: white;
  color: #394968;
}
@media (prefers-reduced-motion: no-preference) {
  .pulse {
    animation: course-flow 1.75s cubic-bezier(0.4, 0.1, 0.55, 0.98) 2 both;
  }
  .next .pulse {
    animation-delay: 0.7s;
  }
  .lit .pulse {
    animation-name: course-hover;
    animation-duration: 1s;
    animation-delay: 0s;
  }
  .center,
  .side button {
    transition:
      box-shadow 0.2s,
      background-color 0.2s;
  }
}
@keyframes course-flow {
  from {
    stroke-dashoffset: 16;
  }
  to {
    stroke-dashoffset: -100;
  }
}
@keyframes course-hover {
  from {
    stroke-dashoffset: 16;
  }
  to {
    stroke-dashoffset: -100;
  }
}
@container (max-width:390px) {
  .rank,
  small,
  .center small {
    font-size: 11px;
  }
  .side button {
    padding: 5px 2px;
    font-size: 12px;
  }
  .center {
    padding: 2px;
  }
  .center strong {
    font-size: 13px;
  }
  .choose select {
    width: 66%;
    font-size: 12px;
  }
}

.network-head .motion-toggle {
  margin-left: auto;
  margin-right: 8px;
  display: grid;
  place-items: center;
  font-size: 17px;
  color: var(--blue);
  width: 26px;
  height: 26px;
  border-radius: 50%;
}
.motion-toggle:hover {
  background: #dce7fc;
}
.orbit {
  position: absolute;
  left: 50%;
  top: 50%;
  width: min(46.4cqw, 160px);
  transform: translate(-50%, -50%);
  aspect-ratio: 1;
  pointer-events: none;
  background: radial-gradient(circle, #90eadc8a 18%, #c5f4ed80 44%, transparent 70%);
}
.orbit svg {
  width: 100%;
  height: 100%;
  stroke: #849fdf;
  fill: none;
}
.orbit .dial {
  stroke: var(--blue);
  transform: rotate(-31deg);
}
.network:not(.still) .dial {
  animation: orbit-in 3.6s cubic-bezier(0.2, 0.66, 0.32, 1) both;
}
.network:not(.still) .side button {
  transition:
    box-shadow 0.18s,
    translate 0.24s;
}
.network:not(.still) .side button:hover {
  translate: 0 -2px;
  box-shadow: 0 4px 7px #13564b15;
}
@keyframes orbit-in {
  from {
    transform: rotate(-226deg);
  }
  to {
    transform: rotate(-31deg);
  }
}
@container (max-width:285px) {
  .center strong {
    font-size: 12px;
  }
  .center small {
    display: none;
  }
  .side {
    width: 30%;
  }
}
</style>
