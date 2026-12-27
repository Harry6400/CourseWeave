<script setup lang="ts">
import TeachingSelect from '../../components/TeachingSelect.vue'
import { computed, nextTick, ref, watch } from 'vue'
import { ArrowDown, ArrowUp, VideoPlay } from '@element-plus/icons-vue'
import type { Node } from '../../graph/topology'
import type { Draft } from '../lesson'
import { pickedExamples, exampleCode } from './lessonExamples'
import { lessonRoutes } from './walkthrough'
import ScenicPath from './ScenicPath.vue'
import PythonSnippet from '../../graph/PythonSnippet.vue'

const props = defineProps<{ nodes: Node[]; draft: Draft; version: number; locked: boolean }>()
const emit = defineEmits<{ append: [text:string]; rehearse: [topic: string]; locate: [] }>()
const open = ref(false)
const picker = ref<{ focus: () => void }>()
defineExpose({ reveal() {
  open.value = true
  void nextTick(() => picker.value?.focus())
} })
const topic = ref('')
const branch = ref(0)
const step = ref(0)
const minutes = ref<15|30|45>(15)
const ready = computed(() => props.version === props.draft.graphVersion)
const bank = computed(() => pickedExamples(props.nodes, props.nodes.map(n => n.id)))
const selected = computed(() => ready.value ? pickedExamples(props.nodes,props.draft.knowledgeNodeIds) : [])
const item = computed(() => bank.value.find(c => c.topic === topic.value) ?? selected.value[0] ?? bank.value[0])
const related = computed(() => !!item.value && selected.value.includes(item.value))
const routes = computed(() => item.value ? lessonRoutes(item.value,minutes.value) : [])
const plan = computed(() => routes.value[branch.value])
const current = computed(() => plan.value?.steps[step.value])
const written = computed(() => plan.value && props.draft.probes.includes(plan.value.text))
function select(b: number, i: number) {
  branch.value = b
  step.value = i
}
watch([() => props.draft, () => props.version, () => props.draft.knowledgeNodeIds.join(','),
  () => props.draft.graphVersion], () => { topic.value = ''; select(0,0) })
watch(item, () => { step.value = 0 })
</script>
<template>
  <section v-if="item && current" class="walkthrough" aria-label="课堂路线预演">
    <header>
      <button type="button" class="heading" :aria-expanded="open" @click="open = !open">
        <el-icon><ArrowUp v-if="open"/><ArrowDown v-else/></el-icon>课堂路线预演
      </button>
      <button v-if="!open" class="preview-choice" @click="open = true">
        对比两种讲法 · 15 / 30 / 45 分钟
      </button>
      <TeachingSelect v-show="open" ref="picker" label="预演例题" :model-value="item.topic"
        :options="bank.map(e => ({ value: e.topic, label: e.topic + (selected.includes(e) ? ' · 已关联' : '') }))"
        @change="topic = $event" />
      <TeachingSelect v-show="open" label="预演时长" v-model="minutes"
        :options="([15, 30, 45] as const).map(value => ({ value, label: value + ' 分钟' }))" />
      <div v-if="open" class="modes">
        <button v-for="(r,i) in routes" :key="i" :aria-pressed="branch===i" @click="select(i,0)">{{ r.name }}</button>
      </div>
    </header>
    <template v-if="open">
      <div class="split-view">
        <ScenicPath :routes="routes" :branch="branch" :step="step" @select="select"/>
        <div class="prompt" aria-live="polite">
          <small>第 {{ step + 1 }} 步　·　{{ current.from }}–{{ current.to }} 分钟</small>
          <h3>{{ current.name }}</h3>
          <p>{{ current.prompt }}</p>
          <button @click="step = (step + 1) % 3">{{ step === 2 ? '回到起点' : '下一步　' + plan.steps[step+1].name }} →</button>
        </div>
      </div>
      <footer>
        <details :key="item.topic + branch + minutes">
          <summary>查看例题与完整安排</summary>
          <p>{{ item.question }}</p>
          <PythonSnippet :code="exampleCode(item)"/>
          <b>教师参考输出</b><samp>{{ item.result }}</samp>
          <p v-for="s in plan.steps" :key="s.name"><b>{{ s.from }}–{{ s.to }} 分　{{ s.name }}</b>　{{ s.prompt }}</p>
        </details>
        <span v-if="!ready">示例预览 · 原草稿图谱版本待核对</span>
        <span v-else-if="!related">仅预览 · 例题未关联到草稿</span>
        <span v-else-if="written" role="status">已在教师追问中</span>
        <button v-if="related" type="button" :disabled="locked" @click="emit('rehearse',item.topic)">
          <el-icon><VideoPlay/></el-icon>试讲
        </button>
        <button class="apply" v-if="!related" @click="emit('locate')">{{ ready ? '去关联知识点' : '核对版本' }}</button>
        <button class="apply" v-else :disabled="locked || !!written" @click="emit('append', plan.text)">追加到教师追问</button>
      </footer>
    </template>
  </section>
</template>
<style scoped>
.walkthrough{background:#fff;border:1px solid #dce7fc;border-radius:16px;margin-bottom:16px;overflow:hidden;color:var(--blue-dark);container-type:inline-size}
header,footer,.modes,button{display:flex;align-items:center;gap:9px;flex-wrap:wrap}
header,footer{padding:12px 17px}
button,summary{cursor:pointer;color:var(--blue);font:inherit;font-size:13px;font-weight:600}
button{border:0;background:none;padding:7px 8px;gap:5px}
button:disabled{opacity:.48;cursor:default}
.heading{color:var(--blue-dark);font-size:16px;padding-left:0}
.preview-choice{margin-left:auto;color:var(--blue);padding:0;font-size:13px}
.teaching-select:first-of-type { --picker-width: 225px; }
.teaching-select:last-of-type { --picker-width: 120px; }
.modes{margin-left:auto;border-radius:9px;gap:2px;background:var(--soft);padding:3px}
.modes button[aria-pressed=true],.apply{background:var(--blue);color:white;border-radius:7px}
button:not(:disabled):hover,summary:hover{text-decoration:underline;text-underline-offset:4px}
.split-view{display:grid;grid-template-columns:minmax(0,1.8fr) minmax(280px,1fr)}
.prompt{padding:18px;background:#f5faf7;border-block:1px solid #d9e9df;display:flex;flex-direction:column;align-items:flex-start;justify-content:center}
.prompt small{font-weight:600;color:var(--blue);font-size:12px}
h3{margin:6px 0 0;font-size:18px}
p{font-size:13px;color:var(--blue);line-height:1.75;margin:6px 0;overflow-wrap:anywhere}
.prompt button{padding-left:0}
footer span{font-size:12px;color:var(--muted)}
details{margin-right:auto;min-width:0}
details[open]{flex-basis:100%}
:deep(pre){background:var(--ink);white-space:pre-wrap;color:white;padding:14px;border-radius:10px;overflow-wrap:anywhere}
samp{display:block;white-space:pre-wrap;font-size:13px;padding:8px;background:#f1f6f3}
@container(max-width:740px){.split-view{grid-template-columns:100%}.prompt{padding:12px 16px}.modes{margin-left:0}header,footer{padding:10px;gap:6px}}
</style>
