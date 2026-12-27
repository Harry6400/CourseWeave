<script setup lang="ts">
import { computed, defineAsyncComponent, inject } from 'vue'
import { useRoute } from 'vue-router'
import TeacherSchedule from './TeacherSchedule.vue'

const Overview = defineAsyncComponent(() => import('./TeacherWorkbenchView.vue'))
const route = useRoute()
const topbar = inject<string>('teacherTopbar', '')
// Original class links open the existing brief, including its stale-class guard.
const overview = computed(() => route.query.view === 'overview' ||
  (route.query.classId !== undefined && route.query.view !== 'schedule'))
</script>

<template>
  <template v-if="overview">
    <Teleport defer v-if="topbar" :to="topbar">
      <RouterLink class="return" :to="{ path: '/teacher/workbench', query: { view: 'schedule', classId: route.query.classId, lessonClass: route.query.lessonClass, date: route.query.date, catalogNodeId: route.query.catalogNodeId, time: route.query.time } }">← 教学日程</RouterLink>
    </Teleport>
    <Overview />
  </template>
  <TeacherSchedule v-else />
</template>

<style scoped>
.return { text-decoration: none; color: var(--blue); }
.return:hover { text-decoration: underline; }
</style>
