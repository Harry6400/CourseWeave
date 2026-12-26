<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowRight } from '@element-plus/icons-vue'
import { code, connectionTo, kind, relations, type Edge, type Index, type Neighborhood } from './topology'
import type { Badges } from './insight'

const props = defineProps<{
  index: Index
  area: Neighborhood
  selected?: number
  badges?: Badges
}>()
const emit = defineEmits<{ choose: [id: number]; center: [id: number] }>()
const columns = ref<HTMLElement>()
const chosen = computed(() => props.selected != null && props.area.via.has(props.selected) ? props.selected : undefined)
const route = computed(() => {
  const layers = props.area.layers
  const end = chosen.value ?? layers[layers.length - 1]?.[0]
  return end == null ? [] : connectionTo(props.area, end)
})
const onRoute = computed(() => new Set(route.value.map(step => step.id)))
const name = (id: number) => props.index.byId.get(id)?.nodeName ?? ''
const duplicates = computed(() => new Set(props.index.checks.get('名称重复')?.map(n => n.nodeName)))
function describe(edge: Edge) {
  const from = name(edge.sourceNodeId)
  const to = name(edge.targetNodeId)
  switch (kind(edge)) {
    case 'PREREQUISITE': return from + ' 是 ' + to + ' 的先修知识'
    case 'RELATED': return from + ' 与 ' + to + ' 相关'
    case 'APPLIES_TO': return from + ' 应用于 ' + to
    default: return from + ' ' + (relations[kind(edge)] || kind(edge)) + ' ' + to
  }
}
function mark(id: number) {
  const badge = props.badges?.get(id)
  return [name(id), code(props.index.byId.get(id)!), badge?.text].filter(Boolean).join(' · ')
}
function move(event: KeyboardEvent) {
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return
  const item = event.target as HTMLButtonElement
  const group = item.parentElement!
  const target = event.key === 'Home' ? group.firstElementChild : event.key === 'End' ? group.lastElementChild :
    event.key === 'ArrowUp' ? item.previousElementSibling : item.nextElementSibling
  event.preventDefault()
  if (target instanceof HTMLButtonElement) target.focus()
}
// Scroll just the affected columns. Scrolling the whole page would hide the route.
watch(route, () => {
  columns.value?.querySelectorAll<HTMLElement>('.stops .along').forEach(item => {
    const box = item.parentElement!
    const top = item.offsetTop
    if (top < box.scrollTop || top + item.offsetHeight > box.scrollTop + box.clientHeight)
      box.scrollTop = Math.max(0, top - (box.clientHeight - item.offsetHeight) / 2)
  })
}, { flush: 'post' })
</script>

<template>
  <section class="connections" aria-label="按最短距离分层的知识点">
    <div class="trace">
      <div class="guide">
        <span>{{ chosen == null ? '示例关系' : '一条最短联系' }}</span>
        <button v-if="chosen != null" type="button" @click="emit('center', chosen)">
          以所选为中心 <el-icon><ArrowRight /></el-icon>
        </button>
        <span v-else>点选下方知识点，查看它和中心点的关系</span>
      </div>
      <div class="route" aria-live="polite" aria-atomic="true">
        <template v-for="({ id, edge }, i) in route" :key="id">
          <span v-if="edge" class="edge" role="img" :aria-label="describe(edge)" :title="describe(edge)"
            :class="{ both: kind(edge) === 'RELATED' }">
            {{ relations[kind(edge)] || kind(edge) }}
            <svg aria-hidden="true" viewBox="0 0 48 10">
              <path d="M1 5H47"/>
              <path v-if="edge.targetNodeId === id || kind(edge) === 'RELATED'" d="m42 1 5 4-5 4"/>
              <path v-if="edge.sourceNodeId === id || kind(edge) === 'RELATED'" d="M6 1 1 5l5 4"/>
            </svg>
          </span>
          <button type="button" :class="{ start: !i, destination: id === chosen }" :title="mark(id)"
            @click="emit('choose', id)">{{ name(id) }}</button>
        </template>
      </div>
    </div>
    <div class="columns" ref="columns" :style="{ '--steps': area.layers.length }">
      <section v-for="(layer, i) of area.layers" :key="i">
        <h3>{{ ['直接相连', '第二层', '第三层'][i] }} <span>{{ layer.length }}</span></h3>
        <div class="stops" :class="{ spread: area.layers.length === 1 }" @keydown="move">
          <button v-for="(id, j) of layer" :key="id" type="button" :title="mark(id)"
            :aria-label="mark(id)" :aria-pressed="id === chosen"
            :class="{ along: onRoute.has(id), muted: badges?.get(id)?.muted }"
            :tabindex="onRoute.has(id) || (!j && !layer.some(value => onRoute.has(value))) ? 0 : -1"
            @click="emit('choose', id)">
            <i v-if="badges?.has(id)" aria-hidden="true" :style="{ background: badges.get(id)?.ink }" />
            <span>{{ name(id) }}<small v-if="duplicates.has(name(id))">{{ code(index.byId.get(id)!) }}</small></span>
            <el-icon v-if="id === chosen" aria-hidden="true"><ArrowRight /></el-icon>
          </button>
        </div>
      </section>
    </div>
  </section>
</template>

<style scoped>
.connections {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 240px;
  font-size: 13px;
  color: var(--ink);
  container-type: inline-size;
}
button {
  font: inherit;
  color: inherit;
  border: 0;
  border-radius: 6px;
  cursor: pointer;
  background: transparent;
  transition: background-color .12s, color .12s;
}
button:focus-visible { outline: 2px solid var(--blue); outline-offset: -2px; }
.trace {
  padding: 10px 16px 15px;
  border-bottom: 1px solid var(--line);
  background: linear-gradient(110deg, #f5f9ff, #f4f9fa);
}
.guide, .route, h3, .stops button { display: flex; align-items: center; gap: 8px; }
.guide { justify-content: space-between; min-height: 28px; font-size: 12px; color: var(--muted); }
.guide span:first-child { font-weight: 600; color: #3c527b; white-space: nowrap; }
.guide button { display: flex; align-items: center; min-height: 28px; gap: 3px; color: var(--blue); }
.guide button:hover { text-decoration: underline; }
.route { margin-top: 6px; gap: clamp(4px, 1cqw, 12px); }
.route button {
  flex: 1;
  min-width: 0;
  padding: 7px 4px;
  line-height: 1.5;
  text-wrap: balance;
  font-weight: 550;
  overflow-wrap: anywhere;
  background: white;
  border: 1px solid #c6d5ee;
}
.route .start { color: #16459d; border-color: #b4c9f8; background: #e6efff; }
.route .destination { color: white; background: var(--blue); border-color: var(--blue); }
.route button:hover { box-shadow: 0 0 0 1px var(--blue); }
.edge { display: grid; width: clamp(32px, 8cqw, 64px); text-align: center; font-size: 12px; color: #3e6285; }
.edge svg { width: 100%; height: 10px; fill: none; stroke: currentColor; stroke-width: 1.5; }
.edge.both svg path:first-child { stroke-dasharray: 4 2; }
.columns {
  display: grid;
  grid-template-columns: repeat(var(--steps), minmax(0, 1fr));
  flex: 1;
  min-height: 0;
}
.columns section { min-height: 0; display: flex; flex-direction: column; }
.columns section + section { border-left: 1px solid var(--line); }
h3 { margin: 0; padding: 12px 14px 8px; font-size: 13px; font-weight: 600; }
h3 span { color: var(--muted); font-size: 12px; font-weight: 450; font-variant-numeric: tabular-nums; }
.stops { position: relative; overflow-y: auto; scrollbar-width: thin; padding: 0 6px 8px; }
.stops.spread { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(160px, 100%), 1fr)); }
.stops button { min-height: 36px; line-height: 1.5; width: 100%; text-align: left; padding: 6px 9px; overflow-wrap: anywhere; }
.stops small { display: block; font-size: 12px; color: var(--muted); }
.stops i { width: 6px; height: 6px; border-radius: 50%; flex-shrink: 0; }
.muted:not(.along) { color: var(--muted); }
.stops button:hover, .stops .along { background: var(--soft); color: var(--blue); }
.stops .along { font-weight: 550; }
.stops button[aria-pressed=true] { background: #e0ebff; color: var(--blue-dark); box-shadow: inset 3px 0 var(--blue); }
.stops .el-icon { margin-left: auto; }
@container (max-width: 485px) {
  .trace { padding: 6px 10px 10px; }
  .guide { flex-wrap: wrap; gap: 2px 8px; }
  .route { display: grid; grid-template-columns: minmax(0, 1fr) 38px minmax(0, 1fr); gap: 4px; }
  .route button { padding: 5px 4px; }
  .route .edge { width: 100%; }
  /* Read across the top, down the right side, then back along the bottom. */
  .route .edge:nth-child(4) { grid-area: 2 / 3; display: flex; justify-content: center; gap: 5px; }
  .route .edge:nth-child(4) svg { width: 20px; height: 20px; transform: rotate(90deg); }
  .route button:nth-child(5) { grid-area: 3 / 3; }
  .route .edge:nth-child(6) { grid-area: 3 / 2; }
  .route .edge:nth-child(6) svg { transform: rotate(180deg); }
  .route button:nth-child(7) { grid-area: 3 / 1; }
  h3 { padding: 9px 5px; font-size: 12px; gap: 4px; }
  .stops { padding-inline: 3px; }
  .stops button { padding: 6px; gap: 4px; }
  .stops .el-icon { display: none; }
}
@media (pointer: coarse) { .stops button, .guide button { min-height: 40px; } }
</style>
