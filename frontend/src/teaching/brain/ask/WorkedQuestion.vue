<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowRight, View, Hide } from '@element-plus/icons-vue'
import type { Index, Node } from '../../graph/topology'
import { pickedExamples, exampleCode } from '../../studio/design/lessonExamples'
import PythonSnippet from '../../graph/PythonSnippet.vue'
const props = defineProps<{ index: Index; topic: Node; shown: number[]; expanded: boolean }>()
const emit = defineEmits<{ choose: [id: number] }>()
const example = computed(() => pickedExamples(props.index.nodes, [props.topic.id])[0])
const show = ref(false)
const prediction = ref('')
const links = computed(() => [
  { label: '先修', ids: [...new Set(props.index.before.get(props.topic.id))] },
  { label: '后续', ids: [...new Set(props.index.after.get(props.topic.id))] },
].map(g => ({ ...g, ids: g.ids.filter(id => !props.shown.includes(id)) })).filter(g => g.ids.length))
const normalize = (s: string) => s.trim().replace(/\r\n/g,'\n')
</script>
<template>
  <section v-if="links.length || example" class="worked" aria-label="随堂例题和相邻知识点">
    <div v-for="g in links" :key="g.label" class="chain">
      <span>{{ g.label }}</span>
      <button v-for="id in g.ids.slice(0,4)" :key="id" @click="emit('choose',id)">
        {{ index.byId.get(id)?.nodeName }} <el-icon><ArrowRight /></el-icon>
      </button>
      <small v-if="g.ids.length > 4">等 {{ g.ids.length }} 点</small>
    </div>
    <details v-if="example" :open="expanded">
      <summary>用一道题讲清「{{ topic.nodeName }}」</summary>
      <p>{{ example.question }}</p>
      <PythonSnippet :code="exampleCode(example)" />
      <textarea v-model="prediction" rows="2" aria-label="预测输出" maxlength="2000"
        placeholder="先写下预测输出，再对照示例。可留空" />
      <button class="reveal" type="button" :aria-expanded="show" @click="show = !show">
        <el-icon><Hide v-if="show"/><View v-else/></el-icon>{{ show ? '收起讲解' : '对照结果与讲解' }}
      </button>
      <div v-if="show" role="status" class="solution">
        <b>{{ !prediction.trim() ? '示例输出' : normalize(prediction) === normalize(example.result)
          ? '预测文本与示例一致' : '预测文本有差异，核对值、空格与换行' }}</b>
        <samp>{{ example.result }}</samp>
        <p>{{ example.why }}</p>
        <strong>再问一步</strong>　{{ example.transfer }}
      </div>
      <small>课程示例 · 只比对文本，不执行输入。切换题目后清空预测。</small>
    </details>
  </section>
</template>
<style scoped>
.worked{margin:15px 0;padding-top:12px;border-top:1px solid #dce7fc;min-width:0}
.chain,button{display:flex;align-items:center;gap:5px;flex-wrap:wrap}
.chain+.chain{margin-top:6px}
span,small{font-size:12px;color:var(--muted)}
button,summary{cursor:pointer;color:var(--blue);font-family:inherit}
button{font-size:13px;border:1px solid #dce7fc;border-radius:7px;background:#fff;padding:5px 8px}
button:hover{background:var(--soft)}
summary{font-weight:650}
details{margin-top:12px;padding:12px 14px;background:var(--soft);border-radius:10px}
p{margin:10px 0}
:deep(pre){white-space:pre-wrap;background:var(--ink);color:var(--wash);padding:12px;border-radius:7px;overflow-wrap:anywhere}
textarea,samp{font:13px/1.6 Consolas,monospace;white-space:pre-wrap;display:block;box-sizing:border-box;padding:9px;width:100%;border-radius:7px;background:#fff}
textarea{border:1px solid #b8ccf5;resize:vertical}
.reveal{margin:9px 0}
.solution{padding:8px 0}
.solution b,strong{color:var(--blue-dark)}
</style>
