<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { ArrowLeft, Calendar, Check, Clock } from '@element-plus/icons-vue'

const taskTypeLabels: Record<string, string> = {
  HOMEWORK: '作业', EXAM: '测验', READING: '阅读', VIDEO: '视频', CHECKIN: '签到',
}

defineProps<{
  backLabel: string
  backTo?: string
  title?: string
  status?: string
  tone?: string
  kind?: string
  deadline?: string
  score?: number
  unscored?: boolean
  allowLate?: boolean
}>()
defineEmits<{ back: [] }>()
</script>

<template>
  <header class="detail-header">
    <div class="detail-actions">
      <RouterLink v-if="backTo" class="back-link" :to="backTo">
        <el-icon><ArrowLeft /></el-icon>{{ backLabel }}
      </RouterLink>
      <button v-else class="back-link" type="button" @click="$emit('back')">
        <el-icon><ArrowLeft /></el-icon>{{ backLabel }}
      </button>
      <slot name="actions" />
    </div>
    <template v-if="title">
      <div class="title-row">
        <h1>{{ title }}</h1>
        <span v-if="status" class="status-chip" :class="tone">{{ status }}</span>
      </div>
      <div class="header-meta">
        <span v-if="kind">{{ taskTypeLabels[kind.toUpperCase()] ?? kind }}</span>
        <span v-if="deadline"><el-icon><Calendar /></el-icon> 截止时间：{{ deadline }}</span>
        <span v-if="unscored">只记录完成情况，不计入总评</span>
        <span v-else-if="score"><el-icon><Check /></el-icon> 总分：{{ score }}</span>
        <span v-if="allowLate"><el-icon><Clock /></el-icon> 允许迟交</span>
      </div>
    </template>
    <slot />
  </header>
</template>

<style scoped>
.detail-header {
  flex: none; padding: 24px 28px; background: white; border: 1px solid #edf0f5;
  border-radius: 18px; box-shadow: 0 4px 18px rgb(25 40 74 / 4%); color: #1d2129;
}
.detail-actions, .title-row { display: flex; align-items: center; justify-content: space-between; gap: 20px }
.detail-actions { flex-wrap: wrap; gap: 8px; margin-bottom: 18px }
.back-link {
  display: inline-flex; align-items: center; gap: 6px; padding: 0; border: none;
  color: #4e5969; background: transparent; font: inherit; font-size: 14px;
  text-decoration: none; cursor: pointer;
}
.back-link:hover { color: var(--el-color-primary) }
.title-row { align-items: flex-start }
h1 { margin: 0; font-size: 26px; line-height: 1.25; overflow-wrap: anywhere; min-width: 0 }
.status-chip { flex-shrink: 0; padding: 7px 12px; border-radius: 999px; font-size: 13px; font-weight: 700 }
.primary { color: #145e56; background: #e3f3ef }
.success { color: #166650; background: #def3ea }
.warning { color: #915008; background: #fff3df }
.danger { color: #fff; background: #f53f3f }
.header-meta { display: flex; flex-wrap: wrap; gap: 8px 18px; margin-top: 18px; color: #637083; font-size: 13px }
.header-meta span { display: flex; align-items: center; gap: 8px }
@media (max-width: 720px) {
  .detail-header { padding: 18px }
  .title-row { flex-wrap: wrap; gap: 10px }
  h1 { font-size: 22px }
}
@media (max-width: 680px) {
  .detail-header { padding: 16px }
  h1 { font-size: 21px }
  .status-chip { padding: 5px 9px }
}
@media (max-height: 740px), (max-width: 720px) {
  .detail-header { padding-block: 14px }
  .detail-actions { margin-bottom: 9px }
  .header-meta { margin-top: 9px }
}
@media (max-height: 560px) and (min-width: 761px) {
  .detail-header { display: grid; align-items: center; column-gap: 18px; grid-template-columns: auto minmax(0, 1fr); padding: 10px 18px }
  .detail-actions { margin: 0; flex-direction: column }
  .title-row { align-items: center }
  h1 { font-size: 20px }
  .header-meta { grid-column: 2; margin-top: 4px }
}
</style>
