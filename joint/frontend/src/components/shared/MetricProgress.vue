<script setup lang="ts">
defineProps<{ label: string; value: string | number; percent?: number | null; tone?: 'primary' | 'warning' | 'blue' | 'purple' }>()
</script>
<template>
  <div class="metric-progress" :data-tone="tone">
    <header><span>{{ label }}</span><strong>{{ value }}</strong></header>
    <el-progress v-if="percent!=null" :color="tone && tone !== 'primary' ? 'var(--meter)' : undefined" :percentage="percent" :show-text="false" :aria-label="label" />
    <div v-else class="missing" aria-hidden="true"></div>
    <small v-if="$slots.default"><slot /></small>
  </div>
</template>
<style scoped>
.metric-progress { min-width:0; overflow-wrap:anywhere }
[data-tone="warning"] { --meter:#d88826 }
[data-tone="blue"] { --meter:var(--ws-blue) }
[data-tone="purple"] { --meter:var(--ws-purple) }
header { display:flex; align-items:center; justify-content:space-between; gap:8px; flex-wrap:wrap }
strong { font-variant-numeric:tabular-nums }
.el-progress,.missing { margin:10px 0 }
.missing { height:6px; border-radius:4px; background:repeating-linear-gradient(120deg,#edf0f5 0 4px,transparent 4px 7px) }
small { color:#5f6c80; font-size:13px; line-height:1.6 }
</style>
