<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { MagicStick, ArrowRight } from '@element-plus/icons-vue'
import type { Draft } from '../lesson'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import { pickedExamples, lessonSeed, vacantFields, type Seed } from './lessonExamples'

const props = defineProps<{ nodes: KnowledgeNodeRecord[]; version: number }>()
const draft = defineModel<Draft>({ required: true })
const emit = defineEmits<{ lecture: [topic: string] }>()
const chosen = ref('')
const applied = ref('')
const examples = computed(() =>
  draft.value.graphVersion === props.version ? pickedExamples(props.nodes, draft.value.knowledgeNodeIds) : [],
)
const item = computed(() => examples.value.find((c) => c.topic === chosen.value) ?? examples.value[0])
const seed = computed(() => item.value && lessonSeed(item.value))
const fields = computed(() => (item.value ? vacantFields(draft.value, item.value) : []))
const labels: Record<keyof Seed, string> = {
  title: '标题',
  goal: '目标',
  statement: '学生要求',
  probes: '教师追问',
}
watch([draft, item], () => {
  applied.value = ''
})
function fill() {
  if (!item.value || !seed.value || !fields.value.length) return
  const keys = fields.value
  for (const key of keys) draft.value[key] = seed.value[key]
  applied.value = '已填入' + keys.map((k) => labels[k]).join('、') + '，请核对后保存。'
}
</script>
<template>
  <aside v-if="item && seed && draft.type === 'HOMEWORK'" class="seed" aria-label="图谱备课示例">
    <header>
      <el-icon><MagicStick /></el-icon>图谱例题
      <select
        v-if="examples.length > 1"
        aria-label="选择例题"
        :value="item.topic"
        @change="chosen = ($event.target as HTMLSelectElement).value"
      >
        <option v-for="option in examples" :key="option.topic">{{ option.topic }}</option>
      </select>
      <span v-else>{{ item.topic }}</span>
    </header>
    <b>{{ item.question }}</b>
    <details :key="item.topic">
      <summary>核对题面与教师答案</summary>
      <p>{{ seed.statement }}</p>
      <strong>仅教师可见</strong>
      <p>{{ seed.probes }}</p>
    </details>
    <div>
      <button type="button" v-if="fields.length" @click="fill">填入 {{ fields.length }} 个空白项</button>
      <button type="button" class="tutor" @click="emit('lecture', item.topic)">
        用数字助教试讲<el-icon><ArrowRight /></el-icon>
      </button>
    </div>
    <small role="status">{{
      applied ||
      (fields.length
        ? '只填入' + fields.map((k) => labels[k]).join('、') + '，保留已写内容。'
        : '任务已有内容，可展开示例对照。')
    }}</small>
  </aside>
</template>
<style scoped>
.seed {
  background: linear-gradient(108deg, var(--soft), #f3f8fe);
  padding: 14px 16px;
  margin: 10px 0 16px;
  border: 1px solid #dce7fc;
  border-radius: 11px;
  color: var(--blue-dark);
  font-size: 14px;
  line-height: 1.65;
}
header,
div,
button {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}
header {
  font-weight: 650;
  color: var(--blue);
  margin-bottom: 5px;
}
header span {
  margin-left: auto;
  color: var(--muted);
  font-size: 13px;
}
select {
  max-width: 75%;
  background: white;
  border: 1px solid #b8ccf5;
  border-radius: 6px;
  padding: 5px;
  color: var(--blue);
  cursor: pointer;
}
summary {
  cursor: pointer;
  margin: 5px 0;
  color: var(--blue);
  font-size: 13px;
}
p {
  white-space: pre-wrap;
}
div {
  margin: 9px 0 4px;
}
button {
  padding: 6px 11px;
  border: 1px solid #b8ccf5;
  border-radius: 7px;
  cursor: pointer;
  color: var(--blue);
  background: white;
  font-size: 13px;
  font-weight: 550;
}
button:hover {
  border-color: var(--blue);
}
button.tutor {
  background: transparent;
  border-color: transparent;
}
button.tutor:hover {
  text-decoration: underline;
}
</style>
