<script setup lang="ts">
import { computed, ref } from 'vue'
import { ChatDotRound, ArrowRight, Opportunity } from '@element-plus/icons-vue'
import type { Index, Node } from '../topology'
import { unitOrder } from './units'
import cards from '../pythonCards.json'
import PythonSnippet from '../PythonSnippet.vue'

const props = defineProps<{ node: Node; index: Index }>()
const emit = defineEmits<{ ask: [question: string]; go: [id: number]; project: [] }>()
const example = computed(() => cards.find((c) => c.topic === props.node.nodeName.trim()))
const reveal = ref(false)
const prior = computed(() => [...new Set(props.index.before.get(props.node.id))])
const next = computed(() => [...new Set(props.index.after.get(props.node.id))])
const examples = computed(() =>
  (props.index.incident.get(props.node.id) ?? [])
    .filter((e) => e.sourceNodeId === props.node.id && e.relationType === 'CONTAINS')
    .map((e) => e.targetNodeId),
)
const topic = (id: number) => props.index.byId.get(id)?.nodeName
const order = computed(() => unitOrder(props.index, props.node.id))
const route = computed(() => {
  if (prior.value.length) return { text: '先检查学生能否解释', ids: prior.value }
  if (examples.value.length) return { text: '可以从这些概念开始', ids: examples.value }
  if (next.value.length) return { text: '让学生把方法用在', ids: next.value }
  return undefined
})
</script>
<template>
  <section class="cue" aria-label="备课提示">
    <header>
      <el-icon><Opportunity /></el-icon>{{ example ? '预测练习' : '备课提示' }}
      <button @click="emit('ask', '')">
        <el-icon><ChatDotRound /></el-icon>追问
      </button>
    </header>
    <template v-if="example">
      <p>{{ example.question }}</p>
      <button type="button" @click="emit('project')">
        单题投屏<el-icon><ArrowRight /></el-icon>
      </button>
      <details>
        <summary>查看代码与讲解</summary>
        <small v-if="example.code.includes('pd.')">示例已导入 pandas 为 pd</small>
        <PythonSnippet :code="example.code" />
        <button :aria-expanded="reveal" @click="reveal = !reveal">
          {{ reveal ? '收起答案' : '揭晓结果' }}<el-icon><ArrowRight /></el-icon>
        </button>
        <template v-if="reveal"
          ><samp>{{ example.result }}</samp>
          <p>{{ example.why }}</p>
          <p>换个条件，{{ example.transfer }}</p></template
        >
      </details>
    </template>
    <template v-else-if="order.length && order.length <= 12">
      <p>单元内建议顺序 · 按先修关系排列</p>
      <div class="topics">
        <button v-for="(id, i) in order" :key="id" @click="emit('go', id)">
          {{ i + 1 }}　{{ topic(id) }}
        </button>
      </div>
    </template>
    <template v-else-if="route">
      <p>{{ route.text }}</p>
      <div class="topics">
        <button v-for="id in route.ids.slice(0, 3)" :key="id" @click="emit('go', id)">
          {{ topic(id) }}<el-icon><ArrowRight /></el-icon>
        </button>
      </div>
    </template>
    <p v-else>还没有先修或后续记录。可先核对引文，再补上学生开始练习前需要掌握的概念。</p>
    <button v-if="prior.length && next.length" class="links" @click="emit('ask', '它的后续呢')">
      直接先修 {{ prior.length }} 个 · 直接后续 {{ next.length }} 个 <el-icon><ArrowRight /></el-icon>
    </button>
  </section>
</template>
<style scoped>
.cue {
  background: linear-gradient(115deg, var(--soft), var(--soft));
  color: var(--blue);
  padding: 11px 12px;
  font-size: 13px;
  border-radius: 11px;
  line-height: 1.6;
  margin: 11px 0;
}
header,
button,
.topics {
  display: flex;
  gap: 5px;
  align-items: center;
}
header {
  font-weight: 650;
  color: var(--blue);
}
header > i {
  font-size: 16px;
}
p {
  margin: 6px 0;
}
button,
summary {
  color: var(--blue);
  background: transparent;
  border: none;
  padding: 2px 0;
  font: inherit;
  cursor: pointer;
  text-align: left;
  font-weight: 550;
  min-height: 26px;
}
button:hover,
summary:hover {
  text-decoration: underline;
}
header button {
  font-size: 12px;
  margin-left: auto;
}
.topics {
  flex-wrap: wrap;
}
.topics button {
  background: white;
  border: 1px solid #b8ccf5;
  padding: 3px 6px;
  border-radius: 7px;
  overflow-wrap: anywhere;
}
small,
.links {
  font-size: 12px;
}
.links {
  margin-top: 7px;
  border-top: 1px solid #b8ccf5;
  padding-top: 7px;
  width: 100%;
}
.cue :deep(pre) {
  background: var(--ink);
  border-radius: 7px;
  padding: 9px;
  margin: 6px 0;
}
.cue :deep(code),
samp {
  font:
    12px/1.65 Consolas,
    monospace;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
samp {
  display: block;
  font-size: 14px;
  font-weight: bold;
}
</style>
