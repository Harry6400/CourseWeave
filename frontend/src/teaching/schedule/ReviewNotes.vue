<script setup lang="ts">
import { onMounted, ref } from 'vue'
import type { SchedulePreview } from '../api/schedule'
defineProps<{ plan: SchedulePreview }>()
const panel = ref<HTMLElement>()
onMounted(() => {
  // On short screens the scrollable candidate list can otherwise hide warnings below the fold.
  panel.value?.scrollIntoView?.({ block: 'nearest' })
  if (document.activeElement === document.body) panel.value?.focus({ preventScroll: true })
})
</script>

<template>
  <div ref="panel" tabindex="-1" class="review" :class="{ blocked: plan.conflicts.length, caution: !plan.conflicts.length && plan.cautionCount }" role="status">
    <strong>{{ plan.conflicts.length ? '请先解决开课时间冲突' : plan.cautionCount ? '确认安排前，请核对以下提醒' : '开课时间没有冲突' }}</strong>
    <ul v-if="plan.conflicts.length || plan.cautions.length" tabindex="0" aria-label="课次变更提醒">
      <li v-for="message in [...plan.conflicts, ...plan.cautions]" :key="message">{{ message }}</li>
    </ul>
    <div>按课程图谱 V{{ plan.graphVersion }} 核对了本班 {{ plan.prerequisitesChecked }} 条受影响的直接先修关系。<span v-if="plan.unlinkedChapters">{{ plan.unlinkedChapters }} 个章节未关联已确认的知识点，需另行核对。</span></div>
  </div>
</template>

<style scoped>
.review { background: #eef8f6; color: #145c51; padding: 12px 14px; border-radius: 8px; font-size: 13px; line-height: 1.65; overflow-wrap: anywhere; scroll-margin-block: 6px; }
.review.caution { background: #fff6e7; color: #78420a; }
.review.blocked { background: #fff1f0; color: #962c31; }
.review strong { display: block; font-size: 14px; font-weight: 600; margin-bottom: 3px; }
.review ul { margin: 6px 0; padding-left: 19px; max-height: min(176px, 25dvh); overflow-y: auto; overscroll-behavior: contain; }
.review li + li { margin-top: 4px; }
</style>
