<script setup lang="ts">
import { computed, ref } from 'vue'
import type { GraphInsight } from '../api/graphInsight'
import type { chapters } from './topics'
import { displayCount, incomplete, measures, value, type Measure } from './radar'

const props = defineProps<{
  groups: ReturnType<typeof chapters>['groups']
  report: GraphInsight
  selected?: number
}>()
const emit = defineEmits<{ select: [id?: number] }>()
const metric = ref<Measure>('quotes')
const measure = computed(() => measures.find(m => m.id === metric.value)!)
const partial = computed(() => incomplete(props.report, metric.value))
const cells = computed(() => {
  const records = new Map(props.report.nodes.map(n => [n.nodeId, n]))
  return props.groups.map(g => {
    const points = g.points.map(n => ({ name: n.nodeName, has: value(records.get(n.id), metric.value) > 0 }))
    return { ...g, points, count: points.filter(p => p.has).length }
  })
})
const active = computed(() => cells.value.find(g => g.id === props.selected))
const unresolved = computed(() => active.value?.points.filter(n => !n.has) ?? [])
</script>
<template>
  <section class="coverage" aria-label="单元覆盖图" :style="{ '--ink': measure.color }">
    <header>
      <div><h2>单元覆盖</h2><span>每格一个知识点 · 着色表示有{{ measure.title }}记录</span></div>
      <div class="tabs" role="group" aria-label="覆盖依据">
        <button v-for="m in measures" :key="m.id" :aria-pressed="metric === m.id" @click="metric = m.id">
          {{ m.title }}
        </button>
      </div>
    </header>
    <div class="tiles">
      <button v-for="g in cells" :key="g.id" :aria-pressed="g.id === selected"
        :title="g.label + ' · 筛选跟进表'" @click="emit('select', g.id === selected ? undefined : g.id)">
        <span class="name"><em>{{ g.number }}</em><strong>{{ g.label }}</strong></span>
        <span class="line">
          <span class="dots" aria-hidden="true">
            <i v-for="(point,i) in g.points" :key="i" :class="{ has: point.has, unknown: partial && !point.has }" />
          </span>
          <small>{{ displayCount(g.count,partial) }}/{{ g.points.length }}</small>
        </span>
      </button>
    </div>
    <footer v-if="active">
      <strong>{{ active.label }}</strong>
      <span v-if="!unresolved.length">每个知识点都有{{ measure.title }}记录</span>
      <span v-else>{{ partial ? '记录待核对' : '尚无' + measure.title }}　{{ unresolved.slice(0,4).map(n => n.name).join('、') }}{{ unresolved.length > 4 ? ' 等 ' + unresolved.length + ' 点' : '' }}</span>
      <button @click="emit('select', undefined)">取消单元筛选</button>
    </footer>
    <span v-if="partial" class="caution">斜纹表示{{ measure.title }}记录尚未核对完整，覆盖点数为已知下限。</span>
  </section>
</template>
<style scoped>
.coverage{min-width:0;background:white;border:1px solid #dce7fc;border-radius:16px;padding:18px 21px;color:var(--blue-dark)}
header,header>div,.line,.name,footer,.dots{display:flex;gap:9px;align-items:center}
header,header>div,footer{flex-wrap:wrap}
header{justify-content:space-between;margin-bottom:15px}
h2{font-size:17px;margin:0}
header span,.caution,footer{font-size:12px;color:var(--muted)}
button{font:inherit;color:inherit;border:0;background:none;cursor:pointer}
.tabs{gap:2px;padding:3px;background:var(--soft);border-radius:9px}
.tabs button{font-size:12px;padding:6px 9px;border-radius:6px;color:var(--blue)}
.tabs button[aria-pressed=true]{color:var(--blue-dark);background:#fff;box-shadow:0 1px 4px #163a431c;font-weight:650}
.tiles{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(131px,100%),1fr));gap:6px}
.tiles button{text-align:left;padding:10px 6px;border-radius:9px;border:1px solid transparent;background:var(--wash);min-width:0}
.tiles button:hover,.tiles button[aria-pressed=true]{background:var(--soft);border-color:#486fd0}
em{font:600 11px/1.1 system-ui;color:var(--blue)}
.name{gap:5px}
strong{font-size:12px;font-weight:650;line-height:1.35;overflow-wrap:anywhere}
.line{margin-top:8px}
.dots{gap:2px;flex:1;flex-wrap:wrap}
i{height:13px;background:#dce7fc;flex:1 0 4px;max-width:14px;border-radius:2px;transition:background .25s}
i.has{background:var(--ink)}
i.unknown{background:repeating-linear-gradient(120deg,#b8ccf5 0 2px,var(--soft) 2px 4px)}
small{font:550 11px system-ui;color:var(--muted)}
footer,.caution{display:flex;margin-top:12px;line-height:1.6}
footer strong,footer button{color:var(--blue-dark)}
footer button{margin-left:auto;font-weight:600}
</style>
