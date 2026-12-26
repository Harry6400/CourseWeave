<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { computed } from 'vue'
import { Guide, ChatLineRound, Aim, Reading } from '@element-plus/icons-vue'
import { chapters } from '../brain/topics'
import { brainLink } from '../brain/radar'
import type { Index, Node } from '../graph/topology'
import type { GraphInsight } from '../api/graphInsight'

const props = defineProps<{ index: Index; report: GraphInsight; topic: Node }>()
const emit = defineEmits<{ select: [id: number] }>()
const course = computed(() => chapters(props.index))
const unit = computed(() => course.value.byPoint.get(props.topic.id))
const pages = [
  { name: '教学雷达', icon: Aim, id: 'radar' },
  { name: '问课程', icon: ChatLineRound, id: 'ask' },
  { name: '规划路径', icon: Guide, id: 'planner' },
] as const
function selectUnit(id: number) {
  const first = id ? course.value.byPoint.get(id)?.points[0] : course.value.ungrouped[0]
  if (first) emit('select', first.id)
}
</script>
<template>
  <section class="launch" aria-label="围绕一个知识点备课">
    <div class="pick">
      <el-icon><Reading /></el-icon>
      <TeachingSelect v-if="course.groups.length" label="工作台选择单元" :model-value="unit?.id ?? 0"
        :options="[...course.groups.map(g => ({ value: g.id, label: g.number + ' ' + g.label })),
          ...(course.ungrouped.length ? [{ value: 0, label: '未分单元的知识点' }] : [])]" @change="selectUnit" />
      <TeachingSelect label="工作台选择知识点" :model-value="topic.id" @change="emit('select', $event)"
        :options="(unit?.id === topic.id ? [topic, ...unit.points] : unit?.points ?? course.ungrouped)
          .map(n => ({ value: n.id, label: n.nodeName }))" />
    </div>
    <nav aria-label="带着当前知识点继续">
      <RouterLink v-for="p in pages" :key="p.id" :to="brainLink(report, topic.id, p.id)">
        <el-icon><component :is="p.icon" /></el-icon>{{ p.name }}
      </RouterLink>
    </nav>
  </section>
</template>
<style scoped>
.launch,.pick,nav,.launch nav a{display:flex;align-items:center;gap:8px;flex-wrap:wrap;}
.launch{padding:10px 14px;background:linear-gradient(95deg,#e9f6ef,var(--soft));border-block:1px solid #dce7fc;color:var(--blue);font-size:13px;justify-content:space-between}
.pick{flex:1 1 300px;min-width:0}
.launch .teaching-select { min-width: 106px; flex: 1 1 150px; max-width: min(226px, 100%); }
.launch nav a{gap:4px;font-weight:600;text-decoration:none;color:inherit;padding:7px 5px;border-radius:6px}
.launch nav a:hover{background:#fff;box-shadow:0 1px 6px #21443710}
</style>
