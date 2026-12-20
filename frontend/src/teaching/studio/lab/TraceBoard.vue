<script setup lang="ts">
import { computed } from 'vue'
import type { Trace } from './traces'
import AliasDiagram from './AliasDiagram.vue'

const props = defineProps<{ result: Trace; cursor: number }>()
const data = computed(() => props.result.visual)
const current = computed(() => props.result.steps[props.cursor - 1] || props.result.initial)
const visited = computed(() => props.result.steps.slice(0, props.cursor))

function pair(i: number) {
  const sides = visited.value[i]?.pair
  if (!sides) return '·'
  return sides[0] ? (sides[1] ? '两者' : '仅甲') : sides[1] ? '仅乙' : '无'
}

const graph = computed(() => {
  const points = visited.value.map((s) => s.values.map(Number))
  const bound = Math.max(1, ...points.flat().map(Math.abs))
  return [0, 1].map((k) =>
    [0, ...points.map((nums) => nums[k])].map((value, i) => ({
      x: 17 + (i * 436) / props.result.steps.length,
      y: 58 - (value / bound) * 48,
    })),
  )
})
</script>
<template>
  <div class="board">
    <div class="counts">
      <div v-for="(method, k) in result.methods" :key="method">
        <span>{{ method }}</span>
        <strong>{{ current?.values[k] ?? '待推演' }}</strong>
      </div>
    </div>
    <div v-if="data.kind === 'join'" class="matrix">
      <table>
        <caption>
          左侧为行程，顶部为告警。A1 表示 A 线路第 1 天。
        </caption>
        <thead>
          <tr>
            <th scope="col">行程 × 告警</th>
            <th scope="col" v-for="(row, j) in data.right" :key="j">
              <small>R{{ j + 1 }}</small> {{ row }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(trip, i) in data.left" :key="i">
            <th scope="row">
              <small>L{{ i + 1 }}</small> {{ trip }}
            </th>
            <td
              v-for="(_, j) in data.right"
              :key="j"
              :class="{
                selected: i * data.right.length + j + 1 === cursor,
                mismatch: visited[i * data.right.length + j]?.different,
              }"
            >
              <span>{{ pair(i * data.right.length + j) }}</span>
            </td>
          </tr>
        </tbody>
      </table>
      <p>每格表示谁保留这一对。点号表示尚未核对。按来源行拆解，实际库可用其他顺序运算。</p>
    </div>
    <div v-else-if="data.kind === 'alias' && current?.lists">
      <AliasDiagram
        :outer="data.sharedOuter"
        :inner="data.sharedInner"
        :cursor="cursor"
        :lists="current.lists"
      />
    </div>
    <div v-else-if="data.kind === 'loop'" class="loop">
      <svg viewBox="0 0 470 116" aria-hidden="true">
        <path d="M4 58H466" stroke="#bfcfd5" stroke-dasharray="5 6" />
        <g v-for="(points, k) in graph" :key="k" :class="k ? 'b' : 'a'">
          <polyline :points="points.map((p) => p.x + ',' + p.y).join(' ')" stroke-width="3" fill="none" />
          <circle v-for="(p, i) in points" :key="i" :cx="p.x" :cy="p.y" :r="k ? 3 : 7" />
        </g>
      </svg>
      <table>
        <caption>
          实线为甲，虚线为乙。中部横线表示零。
        </caption>
        <thead>
          <tr>
            <th scope="col">n</th>
            <th scope="col" v-for="(v, i) in data.values" :key="i" :class="{ selected: i + 1 === cursor }">
              {{ v }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(name, k) in ['甲', '乙']" :key="k">
            <th scope="row">{{ name }}</th>
            <td
              v-for="(_, i) in data.values"
              :key="i"
              :class="{ selected: i + 1 === cursor, mismatch: visited[i]?.different }"
            >
              {{ visited[i]?.values[k] ?? '·' }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-else-if="data.kind === 'group'" class="group">
      <p>每格是一条记录。A1 表示 A 线路的 1 号告警，横线表示空值。</p>
      <ol>
        <li
          v-for="(row, i) in data.rows"
          :key="i"
          :class="{ selected: i + 1 === cursor, done: i + 1 < cursor }"
        >
          <small>行 {{ i + 1 }}</small
          ><strong>{{ row }}</strong>
        </li>
      </ol>
      <div v-for="(line, i) in data.lines" :key="line" class="bars">
        <b>{{ line }}</b>
        <div v-for="(method, k) in result.methods" :key="method">
          <span>{{ k === 0 ? '甲' : '乙' }}</span>
          <div class="track">
            <div :style="{ width: ((current?.groups?.[k][i] ?? 0) * 100) / data.rows.length + '%' }" />
          </div>
          <strong>{{ current?.groups?.[k][i] ?? '·' }}</strong>
        </div>
      </div>
      <p>按全表线路显示，尚未出现的线路计 0。</p>
    </div>
  </div>
</template>
<style scoped>
.board {
  color: #394968;
  min-width: 0;
  line-height: 1.5;
}
.counts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 16px;
}
.counts > div {
  display: grid;
  align-content: center;
  padding: 10px 16px;
  border-radius: 12px;
  color: var(--blue-dark);
  background: var(--soft);
}
.counts > div + div {
  background: #eaf1fc;
  color: var(--muted);
}
.counts span {
  font-weight: 600;
  font-size: 0.87em;
}
.counts strong {
  font:
    600 clamp(17px, 1.64vw, 27px) / 1.5 'Cascadia Mono',
    Consolas,
    monospace;
  overflow-wrap: anywhere;
}
table {
  width: 100%;
  border-collapse: separate;
  border-spacing: 4px;
  table-layout: fixed;
  text-align: center;
}
small,
caption,
p {
  color: var(--muted);
  font-size: 0.82em;
  text-align: left;
  margin: 0;
}
caption {
  margin: 0 0 6px 3px;
}
.matrix p,
.group p:last-child {
  margin: 8px 3px 0;
}
th,
td,
.group li {
  background: var(--wash);
  border-radius: 7px;
  padding: 8px 2px;
  overflow-wrap: anywhere;
}
th {
  font-weight: 600;
}
th small {
  font-weight: 400;
}
td {
  background: var(--soft);
  font-weight: 600;
  color: var(--blue);
  font-variant-numeric: tabular-nums;
}
.mismatch {
  background: #fff1dc;
  color: #8a4904;
}
.selected {
  box-shadow: inset 0 0 0 2px currentColor;
}
.loop svg {
  display: block;
  margin: auto;
  width: 100%;
  max-height: 15vh;
}
.loop .a {
  stroke: var(--blue);
  fill: var(--blue);
}
.loop .b {
  stroke: var(--muted);
  fill: #fff;
}
.loop .b polyline {
  stroke-dasharray: 6 5;
}
.loop th,
.loop td {
  padding-block: 5px;
}
.group ol {
  display: flex;
  margin: 12px 0;
  gap: 5px;
  list-style: none;
  padding: 0;
}
.group li {
  display: grid;
  justify-items: center;
  flex: 1;
  color: var(--blue-dark);
}
.group .done,
.group .selected {
  color: var(--blue);
  background: var(--soft);
}
.bars {
  display: grid;
  grid-template-columns: auto 1fr 1fr;
  align-items: center;
  gap: 14px;
  margin-block: 9px;
  font-variant-numeric: tabular-nums;
}
.bars > div {
  display: grid;
  grid-template-columns: auto 1fr 1.2em;
  gap: 8px;
  align-items: center;
}
.track {
  background: var(--wash);
  border-radius: 6px;
  height: 11px;
  overflow: hidden;
}
.track div {
  background: var(--blue);
  border-radius: 6px;
  height: 100%;
  transition: width 0.28s ease-out;
}
.bars > div + div .track div {
  background: var(--muted);
}
@media (max-width: 620px) {
  .counts {
    margin-bottom: 10px;
  }
  .counts > div {
    padding: 8px;
  }
  .counts strong {
    font-size: 16px;
  }
  th,
  td {
    font-size: 14px;
  }
  th small {
    display: block;
    text-align: center;
  }
}
@media (prefers-reduced-motion: reduce) {
  .track div {
    transition: none;
  }
}
</style>
