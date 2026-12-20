<script setup lang="ts">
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
function selectUnit(event: Event) {
  const id = Number((event.target as HTMLSelectElement).value)
  const first = id ? course.value.byPoint.get(id)?.points[0] : course.value.ungrouped[0]
  if (first) emit('select', first.id)
}
</script>
<template>
  <section class="launch" aria-label="围绕一个知识点备课">
    <div class="pick">
      <el-icon><Reading /></el-icon>
      <select v-if="course.groups.length" aria-label="工作台选择单元" :value="unit?.id ?? ''" @change="selectUnit">
        <option v-for="g in course.groups" :key="g.id" :value="g.id">{{ g.number }}　{{ g.label }}</option>
        <option v-if="course.ungrouped.length" value="">未分单元的知识点</option>
      </select>
      <select aria-label="工作台选择知识点" :value="topic.id" @change="emit('select', Number(($event.target as HTMLSelectElement).value))">
        <option v-if="unit?.id === topic.id" :value="topic.id">{{ topic.nodeName }}</option>
        <option v-for="n in unit?.points ?? course.ungrouped" :key="n.id" :value="n.id">{{ n.nodeName }}</option>
      </select>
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
select{font:inherit;cursor:pointer;min-width:102px;width:150px;flex:1 1 120px;max-width:min(220px,100%);padding:7px 4px;border:1px solid #dce7fc;border-radius:7px;background:white;color:var(--blue-dark);font-weight:600;text-overflow:ellipsis}
.launch nav a{gap:4px;font-weight:600;text-decoration:none;color:inherit;padding:7px 5px;border-radius:6px}
.launch nav a:hover{background:#fff;box-shadow:0 1px 6px #21443710}
</style>
