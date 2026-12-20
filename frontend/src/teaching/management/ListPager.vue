<script setup lang="ts">
import { watch } from 'vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

const props = defineProps<{ total: number; unit: string }>()
const page = defineModel<number>('page', { required: true })
const size = defineModel<number>('size', { required: true })
watch(size, () => { page.value = 1 })
watch(() => props.total, (total) => {
  page.value = Math.max(1, Math.min(page.value, Math.ceil(total / size.value)))
})
</script>

<template>
  <div class="list-pager">
    <span aria-live="polite">
      共 {{ total }} {{ unit }}
      <template v-if="total > size"> · 第 {{ (page - 1) * size + 1 }}–{{ Math.min(page * size, total) }} 条</template>
    </span>
    <el-config-provider v-if="total > 5" :locale="zhCn">
      <el-pagination v-model:current-page="page" v-model:page-size="size" background :total="total"
        :page-sizes="[5, 10, 20, 50]" :pager-count="5" layout="sizes, prev, pager, next" />
    </el-config-provider>
  </div>
</template>

<style scoped>
.list-pager { display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;padding:15px 20px;color:var(--muted);font-size:13px;font-variant-numeric:tabular-nums }
.list-pager :deep(.el-pagination) { flex-wrap:wrap;gap:6px }
@media(max-width:650px) {
  .list-pager { padding:12px }
  .list-pager :deep(.el-pagination__sizes) { flex-basis:100% }
  .list-pager :deep(.el-pager li) { min-width:25px;margin:1px }
}
</style>
