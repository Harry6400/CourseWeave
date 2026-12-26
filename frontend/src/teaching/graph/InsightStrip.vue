<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { Refresh } from '@element-plus/icons-vue'
import type { TeacherCourse } from '../api/knowledge'
import { layers, type InsightProjection, type Layer, type Tone } from './insight'

defineProps<{
  rooms: TeacherCourse['classes']
  classId?: number
  view?: InsightProjection
  focus?: Tone
}>()
const layer = defineModel<Layer>('layer', { required: true })
const emit = defineEmits<{ room: [id: number]; highlight: [tone?: Tone]; refresh: [] }>()
</script>

<template>
  <div class="class-strip" aria-label="班级着色与筛选">
    <div class="controls">
      <TeachingSelect label="选择图谱教学班" :model-value="classId" :disabled="!rooms.length"
        :title="rooms.find(item => item.id === classId)?.className" :placeholder="rooms.length ? '请选择教学班' : '暂无开放教学班'"
        :options="rooms.map(r => ({ value: r.id, label: '#' + r.id + ' ' + r.className }))" @change="emit('room', $event)" />
      <TeachingSelect v-model="layer" label="图谱着色依据"
        :options="Object.entries(layers).map(([key, label]) => ({ value: key as Layer, label }))" />
      <button
        type="button"
        aria-label="刷新班级数据"
        title="刷新班级数据"
        :disabled="!classId"
        @click="emit('refresh')"
      >
        <el-icon><Refresh /></el-icon>
      </button>
    </div>
    <div v-if="view && view.legend.length" class="legend" role="group" aria-label="按班级数据突出知识点">
      <button type="button" :aria-pressed="!focus" @click="emit('highlight')">全部 {{ view.byId.size }}</button>
      <button
        v-for="entry in view.legend"
        :key="entry.tone"
        type="button"
        :style="{ '--tone': entry.ink, '--soft': entry.soft }"
        :aria-pressed="focus === entry.tone"
        @click="emit('highlight', entry.tone)"
      >
        <i />{{ entry.label }} {{ entry.count }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.class-strip,
.controls,
.legend,
button {
  display: flex;
  align-items: center;
  gap: 6px;
}
.class-strip {
  background: #fafdfe;
  padding: 6px 10px;
  flex-wrap: wrap;
  justify-content: space-between;
  border-bottom: 1px solid var(--line);
}
.controls {
  min-width: 0;
}
button {
  color: #394968;
  border-radius: 6px;
  font: inherit;
  font-size: 12px;
  height: 28px;
}
.controls .teaching-select { --picker-width: 174px; }
.controls .teaching-select :deep(.el-select__wrapper) { min-height: 32px; padding: 4px 9px; font-size: 13px; }
.controls .teaching-select:nth-child(2) { --picker-width: 114px; }
button {
  border: none;
  background: none;
  padding: 0 6px;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.controls button {
  font-size: 15px;
}
button:hover:not(:disabled),
button[aria-pressed='true'] {
  background: var(--soft, var(--soft));
  color: var(--tone, var(--teal));
}
button[aria-pressed='true'] {
  font-weight: 650;
}
.legend {
  overflow: auto;
  scrollbar-width: thin;
  gap: 1px;
}
.legend i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--tone);
}
@container (max-width: 490px) {
  .controls { width: 100%; }
  .controls .teaching-select:first-child { flex: 1; }
  .controls .teaching-select:nth-child(2) { --picker-width: 103px; }
}
@media (pointer: coarse) {
  .controls .teaching-select :deep(.el-select__wrapper), button { min-height: 38px; }
}
</style>
