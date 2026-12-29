<script setup lang="ts">
defineProps<{ title: string; count: string }>()
</script>
<template>
  <div class="catalog-header">
    <h2 class="catalog-title">{{ title }}</h2>
    <span class="catalog-count">{{ count }}</span>
  </div>
</template>
<style scoped>
.catalog-header {
  display:flex; justify-content:space-between; align-items:center; gap:10px; flex-shrink:0;
  padding:20px 24px; border-bottom:1px solid #edf0f5;
}
.catalog-title { margin:0; font-size:16px; font-weight:700; color:#1d2129 }
.catalog-count { white-space:nowrap; font-size:12px; color:#637083; background:#f0f2f6; padding:2px 8px; border-radius:10px }
</style>
