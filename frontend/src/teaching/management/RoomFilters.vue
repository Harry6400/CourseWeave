<script setup lang="ts">
import { Refresh, Search } from '@element-plus/icons-vue'

defineProps<{ options: { id: string; text: string; count: number }[] }>()
defineEmits<{ reset: [] }>()
const search = defineModel<string>('search', { required: true })
const status = defineModel<string>('status', { required: true })
</script>

<template>
  <div class="filter-strip room-filters">
    <div role="group" aria-label="筛选教学班" class="picks">
      <button v-for="item in options" :key="item.id" type="button" :aria-pressed="status === item.id"
        @click="status = item.id">{{ item.text }} <b>{{ item.count }}</b></button>
    </div>
    <el-input v-model="search" :prefix-icon="Search" clearable aria-label="查找教学班" placeholder="班名、班号、学期或邀请码" />
    <el-button v-if="search || status !== 'all'" :icon="Refresh" link type="primary" @click="$emit('reset')">重置</el-button>
  </div>
</template>

<style scoped>
.room-filters { justify-content:space-between }
.picks { display:flex;align-items:center;gap:5px;flex-wrap:wrap;margin-right:auto }
.picks button { border:1px solid transparent;color:#394968;font:inherit;background:none;border-radius:7px;font-size:13px;min-height:32px;padding:4px 8px }
.picks button:hover { background:var(--soft) }
.picks button[aria-pressed=true] { color:var(--blue-dark);background:var(--soft);border-color:#b8ccf5;font-weight:600 }
b { margin-left:3px;font-size:13px;font-variant-numeric:tabular-nums }
.room-filters.filter-strip > .el-input { max-width: 340px; }
@container management (min-width: 710px) {
  .room-filters .picks { width: auto; }
  .room-filters.filter-strip > .el-input { flex: 1 1 205px; }
}
@container management (max-width: 370px) {
  .room-filters .picks { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px; }
  .room-filters .picks button { display: flex; align-items: center; justify-content: space-between; }
}
@media(pointer:coarse){.picks button{min-height:40px}}
@media(max-width:760px) {
  .room-filters.filter-strip > .el-input { max-width:none }
  .picks button { padding:6px }
}
</style>
