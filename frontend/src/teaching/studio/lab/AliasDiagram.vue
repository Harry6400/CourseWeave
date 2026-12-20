<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  outer: boolean
  inner: boolean
  cursor: number
  lists: [number[][], number[][]]
}>()

// Stable labels identify objects even when their values happen to be equal.
const links = computed(() => {
  const replaced = props.cursor === 2
  const ids = [1, replaced ? 5 : 2, props.inner ? 1 : 3, replaced && props.outer ? 5 : props.inner ? 2 : 4]
  const objects = [...new Set(ids)]
  return ids.map((id, i) => ({
    id,
    key: i,
    label: (i < 2 ? 'x' : 'y') + '[' + (i % 2) + ']',
    value: JSON.stringify(props.lists[Math.floor(i / 2)][i % 2]),
    from: [33, 82, 154, 203][i],
    to: ((objects.indexOf(id) + 0.5) * 236) / objects.length,
    shared: ids.indexOf(id) !== ids.lastIndexOf(id),
    first: ids.indexOf(id) === i,
    active: props.cursor === 1 ? id === 1 : id === 5,
  }))
})
</script>
<template>
  <div class="objects">
    <p>{{ outer ? 'x 和 y 指向同一个外层列表' : 'x 和 y 指向不同的外层列表' }} · 连线指向内层列表</p>
    <svg
      viewBox="0 0 430 236"
      role="img"
      :aria-label="links.map((l) => l.label + ' 指向对象 ' + l.id + '，内容 ' + l.value).join('。')"
    >
      <g v-for="link in links" :key="link.key" :class="{ shared: link.shared, active: link.active }">
        <rect x="6" :y="link.from - 20" width="93" height="40" rx="9" />
        <text x="52" :y="link.from + 6">{{ link.label }}</text>
        <path
          :d="'M100 ' + link.from + ' C165 ' + link.from + ' 175 ' + link.to + ' 238 ' + link.to"
          fill="none"
        />
        <path :d="'M229 ' + (link.to - 5) + ' l9 5 -9 5'" fill="none" />
        <template v-if="link.first">
          <rect x="245" :y="link.to - 21" width="178" height="42" rx="10" />
          <text x="276" :y="link.to + 6">#{{ link.id }}</text>
          <text x="358" :y="link.to + 6">{{ link.value }}</text>
        </template>
      </g>
    </svg>
    <small>同一编号代表同一个对象。填色标记本次改动。</small>
  </div>
</template>
<style scoped>
.objects svg {
  width: 100%;
  max-height: min(31vh, 320px);
  display: block;
  margin: 8px auto;
}
.objects p,
.objects small {
  color: var(--muted);
  font-size: 0.84em;
  line-height: 1.5;
  margin: 0;
}
rect {
  fill: var(--wash);
  stroke: #94a2bd;
}
path {
  stroke: #72809b;
  stroke-width: 2.4;
  stroke-linecap: round;
  transition: d 0.3s;
}
text {
  text-anchor: middle;
  font:
    600 18px Consolas,
    monospace;
  fill: #394968;
}
.shared rect {
  fill: var(--soft);
  stroke: #486fd0;
}
.shared path {
  stroke: var(--blue);
}
.active rect {
  stroke: var(--blue);
  stroke-width: 2;
  fill: #b8ccf5;
}
.active path {
  stroke: var(--blue);
  stroke-width: 3;
}
@media (prefers-reduced-motion: reduce) {
  path {
    transition: none;
  }
}
</style>
