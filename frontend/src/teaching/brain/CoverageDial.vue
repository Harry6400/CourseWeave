<script setup lang="ts">
import { computed, ref } from 'vue'
import type { GraphInsight } from '../api/graphInsight'
import type { Brief } from '../workbench/classFocus'
import { coverage, displayCount, type Filter, type Measure } from './radar'
import { useGraphMotion } from '../graph/atlas/motion'

const props = defineProps<{ brief: Brief; report: GraphInsight }>()
const filter = defineModel<Filter>({ required: true })
const { moving } = useGraphMotion()
const data = computed(() => coverage(props.brief, props.report))
const hover = ref<Measure>()
const chosen = computed(() => data.value.find((r) => r.id === (hover.value ?? filter.value)))
</script>
<template>
  <section class="coverage" aria-label="本班覆盖">
    <h2>教学覆盖 <small>按知识点计</small></h2>
    <div class="body">
      <div class="dial" aria-hidden="true">
        <svg viewBox="-94 -94 188 188" :class="{ moving }">
          <circle r="90" fill="none" stroke="#cfdfdf" stroke-width="2" stroke-dasharray="1 8.425" />
          <g
            v-for="(item, i) in data"
            :key="item.id"
            :style="{ '--ink': item.color, '--order': i }"
            :class="{ muted: chosen && chosen !== item }"
          >
            <circle :r="80 - i * 12" stroke="#ecf2f4" />
            <circle
              v-if="item.count"
              class="arc"
              :r="80 - i * 12"
              pathLength="100"
              stroke="var(--ink)"
              stroke-linecap="round"
              :stroke-dasharray="(item.count / brief.rows.length) * 100 + ' 100'"
              transform="rotate(-90)"
            />
          </g>
        </svg>
        <div>
          <strong>{{ chosen ? displayCount(chosen.count, chosen.partial) : brief.rows.length }}</strong
          ><span>{{ chosen?.title ?? '知识点' }}</span>
        </div>
      </div>
      <div class="legend">
        <button
          v-for="item in data"
          :key="item.id"
          :aria-pressed="filter === item.id"
          type="button"
          :style="{ '--ink': item.color }"
          @mouseenter="hover = item.id"
          @mouseleave="hover = undefined"
          @focus="hover = item.id"
          @blur="hover = undefined"
          @click="filter = filter === item.id ? 'all' : item.id"
        >
          <i></i>{{ item.title }} <b>{{ displayCount(item.count, item.partial) }}</b
          ><span>/ {{ brief.rows.length }}</span>
        </button>
      </div>
    </div>
  </section>
</template>
<style scoped>
.coverage {
  min-width: 0;
  background: white;
  border: 1px solid #dce7fc;
  border-radius: 16px;
  padding: 19px 21px;
  container-type: inline-size;
  display: flex;
  flex-direction: column;
}
h2 {
  font-size: 17px;
  margin: 0;
  display: flex;
  gap: 10px;
  align-items: center;
}
small {
  font-size: 12px;
  color: var(--muted);
  font-weight: 400;
}
.body {
  display: grid;
  grid-template-columns: min(45%, 180px) minmax(0, 1fr);
  gap: 5%;
  align-items: center;
  flex: 1;
  margin-top: 8px;
}
.dial {
  display: grid;
  place-items: center;
  min-width: 0;
}
svg,
.dial div {
  grid-area: 1/1;
  width: 100%;
  text-align: center;
}
svg {
  overflow: visible;
  display: block;
}
svg g {
  stroke-width: 8;
  fill: none;
}
.muted {
  opacity: 0.25;
}
.dial div {
  font-size: 12px;
  color: var(--muted);
}
.dial strong {
  color: var(--ink);
  font-size: clamp(21px, 7cqw, 30px);
  display: block;
  line-height: 1.13;
  letter-spacing: -0.7px;
  margin-bottom: 3px;
}
.legend {
  display: grid;
  gap: 4px;
}
button {
  display: flex;
  align-items: center;
  padding: 7px 8px;
  font-size: 13px;
  color: #394968;
  font-family: inherit;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  gap: 7px;
  cursor: pointer;
  white-space: nowrap;
}
button i {
  background: var(--ink);
  width: 9px;
  height: 9px;
  border-radius: 50%;
}
button b {
  margin-left: auto;
  font-size: 15px;
  color: var(--ink);
}
button span {
  color: var(--muted);
  min-width: 26px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
button:hover,
button[aria-pressed='true'] {
  background: color-mix(in srgb, var(--ink) 7%, white);
}
button[aria-pressed='true'] {
  border-color: color-mix(in srgb, var(--ink) 35%, white);
}
.moving g {
  transition: opacity 0.18s;
}
.moving .arc {
  animation: fillArc 0.76s cubic-bezier(0.23, 0.7, 0.32, 1) calc(var(--order) * 80ms) backwards;
}
@keyframes fillArc {
  from {
    stroke-dasharray: 0 100;
    opacity: 0.3;
  }
}
@container (max-width:350px) {
  .body {
    grid-template-columns: 36% 1fr;
    gap: 3%;
  }
  .dial span {
    display: none;
  }
  .legend {
    gap: 0;
  }
  button {
    font-size: 12px;
    gap: 4px;
    padding: 5px 2px;
  }
  button i {
    width: 6px;
    height: 6px;
  }
  button b {
    font-size: 13px;
  }
  button span {
    min-width: auto;
  }
}
@container (max-width:245px) {
  .body {
    grid-template-columns: 1fr;
    gap: 0;
  }
  .dial {
    max-width: 120px;
    justify-self: center;
  }
  .dial span {
    display: block;
    font-size: 10px;
  }
}
</style>
