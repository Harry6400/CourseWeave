<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ label: string; parts: [string, number][]; compact?: boolean }>()
const total = computed(() => props.parts.reduce((sum, part) => sum + part[1], 0))
const colors = ['#087568','#d39538','#6c91b9','#c8d7dd']
</script>

<template>
  <div class="records" role="img" :aria-label="label+'，'+parts.map(([name,n])=>name+' '+n).join('，')">
    <div class="track" aria-hidden="true">
      <span v-for="([name,n],i) in parts" :key="name" :style="{width:(total ? n/total*100 : 0)+'%',background:colors[i]}"/>
    </div>
    <div v-if="!compact" class="legend" aria-hidden="true">
      <span v-for="([name,n],i) in parts" :key="name"><i :style="{background:colors[i]}"/>{{ name }} <b>{{ n }}</b></span>
    </div>
  </div>
</template>

<style scoped>
.records{font-variant-numeric:tabular-nums}
.track{height:10px;border-radius:5px;overflow:hidden;display:flex;background:var(--soft)}
.legend,.legend span{display:flex;align-items:center;flex-wrap:wrap;gap:4px 12px}
.legend{font-size:13px;color:var(--muted);line-height:1.55;margin-top:8px}
.legend span{gap:4px}
.legend i{display:inline-block;width:8px;height:8px;border-radius:50%}
.legend b{color:var(--ink);font-weight:600}
@media(forced-colors:active){.track,.legend i{border:1px solid currentColor}}
</style>
