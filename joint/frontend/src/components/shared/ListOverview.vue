<script setup lang="ts">
import StatsGrid, { type OverviewStat } from './StatsGrid.vue'

defineProps<{
  title: string
  inline?: boolean
  compact?: boolean
  analytics?: boolean
  stats: readonly OverviewStat[]
}>()
</script>

<template>
  <header class="list-overview" :class="{ inline, analytics, compact }">
    <div class="title-area">
      <h1 class="page-title">{{ title }}</h1>
      <slot />
    </div>
    <StatsGrid :stats="stats" :compact="compact" :analytics="analytics" />
  </header>
</template>

<style scoped>
.list-overview {
  display: flex; align-items: center; flex-wrap: wrap; gap: 12px 20px; flex-shrink: 0;
  background: white; border: 1px solid #edf0f5; border-radius: 20px;
  padding: 18px 24px; box-shadow: 0 4px 18px rgb(25 40 74 / 4%);
}
.list-overview:not(.inline) .title-area { margin-right: auto }
.page-title { margin: 0; font-size: 22px; font-weight: 650; color: #20363e }
@media (max-width: 1120px), (max-height: 720px) {
  .list-overview { padding: 14px 18px }
}
@media (max-width: 760px) {
  .page-title { font-size: 19px }
}
@container (max-width:665px) {
  .list-overview.analytics { padding:12px; gap:8px }
}
@media (max-height:600px) {
  .list-overview.analytics { padding:8px 12px; gap:8px }
}
@media (max-height:600px) and (min-width:761px) {
  .list-overview.compact { padding-block:7px }
  .compact .title-area { display:flex; align-items:center; gap:12px }
}
</style>
