<script setup lang="ts">
import { computed } from 'vue'
import { lessonPlan } from './lessonPlan'
const props = defineProps<{ note: string }>()
const plan = computed(() => lessonPlan(props.note))
</script>
<template>
  <section v-if="plan" class="plan">
    <div v-if="plan.source" class="basis">
      <div><strong>{{plan.source.title}}</strong><small>{{plan.source.date}} · 在班 {{plan.source.enrolled}} 人</small></div>
      <span>复测答对 <b>{{plan.source.correct}}</b> / {{plan.source.submitted}} 人</span>
    </div>
    <div v-if="plan.diagnosis.length" class="focus">
      <strong>补讲重点</strong>
      <template v-for="(item,i) in plan.diagnosis" :key="i">
        <div v-if="item.counts" class="counts">
          <b>复测错误 {{item.counts.wrong}} 人</b>
          <span>漏留 {{item.counts.missing}} 人</span><span>漏展开 {{item.counts.repeated}} 人</span>
          <small>两项可重叠 · 待核对 {{item.counts.pending}} 人</small>
        </div>
        <p v-if="item.text">{{item.text}}</p>
      </template>
    </div>
    <ol aria-label="补讲步骤">
      <li v-for="step in plan.steps" :key="step.title">
        <span>{{step.minutes}} 分钟</span><strong>{{step.title}}</strong><p>{{step.text}}</p>
      </li>
    </ol>
  </section>
  <p v-else class="note">{{note}}</p>
</template>
<style scoped>
.note,.plan p { margin:0; white-space:pre-wrap; line-height:1.65; color:#46566b; overflow-wrap:anywhere }
.note { font-size:14px }
.plan { display:grid; gap:9px; min-width:0; color:#26384d; font-size:13px; line-height:1.55; container-type:inline-size }
.basis,.counts { display:flex; flex-wrap:wrap; align-items:center; gap:5px 12px }
.basis { justify-content:space-between; padding:10px 12px; border-radius:10px; background:var(--ws-blue-soft) }
.basis strong,.basis span { color:var(--ws-blue) }
.basis b { font-size:20px; line-height:1.2 }
.basis small { display:block; color:#53637b }
.plan small { font-size:12px }
.focus { display:grid; gap:5px; padding-block:4px }
.focus>strong,.counts b { color:var(--ws-amber) }
.counts span { background:var(--ws-amber-soft); color:var(--ws-amber); padding:2px 7px; border-radius:5px; font-weight:600 }
.counts small { color:#616e80 }
ol { display:grid; list-style:none; gap:6px; margin:0; padding:9px 0 0; border-top:1px solid #e2e9ef }
li { display:grid; grid-template-columns:50px 56px 1fr; align-items:baseline; gap:8px }
li span { color:var(--el-color-primary); font-weight:600; background:#e1f3ef; text-align:center; border-radius:6px; font-size:12px; line-height:22px }
@container(max-width:380px) {
  li { grid-template-columns:50px 1fr; gap:4px 8px }
  li p { grid-column:1/-1 }
}
</style>
