<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import type {MasteryMetric} from '../../api/mastery'
import {classChecks,classEvidence,classMasteryNodes,coverage,invalidateClassEvidence,targetFor,type ClassEvidence} from './classEvidence'
import {timing,confidenceGroups,followUp,recentEvidence,type CheckSummary} from './checkEvidence'
import {attention} from '../grades/attention'
import InfoPanel from '../shared/InfoPanel.vue'
const props=defineProps<{room:number;node:number;supplemental?:boolean;sidebar?:boolean;exam?:MasteryMetric;filtered?:boolean;history?:ClassEvidence;checks?:CheckSummary[]}>()
const data=ref<ClassEvidence>(),rows=ref<CheckSummary[]>([]),exam=ref<MasteryMetric>()
const loading=ref(false),failed=ref(false)
let revision=0
async function load(fresh=false){
  const ticket=++revision
  if(fresh)invalidateClassEvidence(props.room)
  failed.value=false;loading.value=true;data.value=undefined;rows.value=[];exam.value=undefined
  try{
    const [history,checks,metric]=await Promise.all([
      props.history??classEvidence(props.room,fresh),props.checks??classChecks(props.room,fresh),
      props.exam??classMasteryNodes(props.room,fresh).then(nodes=>nodes.find(n=>n.id===props.node))
    ])
    if(ticket===revision){data.value=history;rows.value=checks;exam.value=metric}
  }catch{if(ticket===revision)failed.value=true}finally{if(ticket===revision)loading.value=false}
}
watch(()=>[props.room,props.node,props.exam,props.checks,props.history],()=>void load(false),{immediate:true})
const hw=computed(()=>coverage(data.value,props.node))
const check=computed(()=>recentEvidence(rows.value).get(props.node))
const latest=computed(()=>rows.value.filter(r=>r.preview.nodeId===props.node).sort((a,b)=>b.opened.localeCompare(a.opened))[0])
const comparison=computed(()=>latest.value&&followUp(latest.value,rows.value))
const advice=computed(()=>targetFor(props.node,data.value,rows.value))
const examFlag=computed(()=>exam.value && attention(exam.value))
const hasEvidence=computed(()=>exam.value?.stats.valid || hw.value.total || latest.value)
</script>
<template>
  <section v-if="!supplemental || loading || failed || hw.total || hw.manual || hw.classManual || latest" class="sources" :class="{supplemental,sidebar}" aria-label="教学证据">
    <h3 v-if="!supplemental && !sidebar">教学证据</h3>
    <el-skeleton v-if="loading" :rows="2" animated/>
    <p v-else-if="failed" role="alert">证据读取失败 <el-button link type="primary" @click="load(true)">重试</el-button></p>
    <template v-else>
      <template v-if="sidebar">
        <div v-if="exam?.stats.valid" class="exam">
          <div class="exam-heading">
            <b>考试得分率</b>
            <span v-if="examFlag" class="flag">{{examFlag}}</span>
            <span v-else-if="exam.stats.small">样本较少</span>
          </div>
          <strong :class="{warn:examFlag}">{{exam.stats.rate==null?'—':exam.stats.rate+'%'}}</strong>
          <p>有效 {{exam.stats.valid}} / {{exam.stats.total}} 人<span v-if="exam.stats.weakCount"> · {{exam.stats.weakCount}} 人低于 60%</span></p>
        </div>
        <p v-if="!hasEvidence">暂无本知识点的学情记录</p>
      </template>
      <div class="signals">
        <div v-if="!supplemental && !sidebar"><b>{{filtered?'所选考试':'计分考试'}} · 整体得分率</b>
          <p v-if="exam?.stats.valid">{{exam.stats.rate}}% · {{exam.stats.score}} / {{exam.stats.full}} 分</p>
          <p v-else>无有效成绩</p>
        </div>
        <div v-if="hw.total || (!sidebar && (hw.manual || hw.classManual))"><b>作业覆盖</b>
          <p v-if="hw.total">{{hw.correct}} / {{hw.total}} 份正确 · {{hw.weak}} 份需复习 · {{hw.unknown}} 份待核实</p>
          <p v-if="!sidebar && hw.manual" class="gap-note">另有 {{hw.manual}} 份人工已确认作业未关联知识点覆盖</p>
          <p v-else-if="!sidebar && hw.classManual" class="gap-note">本班另有 {{hw.classManual}} 份人工已确认作业未关联知识点覆盖</p>
        </div>
        <div v-if="!supplemental && check?.retest.submitted"><b>最近有效复测</b>
          <p>{{check.retest.correct}} / {{check.retest.submitted}} 人答对 · {{check.enrolled-check.retest.submitted}} 人未复测</p>
        </div>
        <div v-if="comparison?.count"><b>上次复测 → 最新首答</b>
          <p>可比 {{comparison.count}} 人 · 上次错 {{comparison.missed}} 人，本次转对 {{comparison.improved}} 人</p>
        </div>
      </div>
      <p v-if="!supplemental&&!sidebar&&latest&&timing(latest)">{{timing(latest)}}</p>
      <InfoPanel v-if="hw.total"><template #title>作业明细与整份报告四维均分</template>
        <p>理解错误 {{hw.error}} · 部分覆盖 {{hw.partial}} · 未覆盖 {{hw.missing}}</p>
        <p>{{hw.dimensions.join(' · ')}}</p>
        <p v-for="item in data?.homework.filter(t=>t.nodes[node])" :key="item.taskId">{{item.title}} · {{coverage({...data!,homework:[item]},node).total}} 份</p>
      </InfoPanel>
      <InfoPanel v-if="latest"><template #title>最新练习 · {{latest.preview.title}}</template>
        <p v-if="(supplemental || sidebar) && timing(latest)">{{timing(latest)}}</p>
        <p>未首答 {{latest.enrolled-latest.first.submitted}} 人 · 迟交旧复测未纳入 {{comparison?.late??0}} 人</p>
        <p v-for="g in confidenceGroups(latest.learners)" :key="g.label">{{g.label}} · {{g.people.map(l=>l.name+' #'+l.studentId).join('、')}}</p>
        <p v-if="comparison?.still">两次均错 · {{comparison.still}}</p>
        <p v-if="comparison?.improvedNames">由错转对 · {{comparison.improvedNames}}</p>
        <p v-if="comparison?.slipped">由对转错 · {{comparison.slipped}}</p>
      </InfoPanel>
      <p v-if="advice">补练建议 · {{advice}}</p>
      <InfoPanel v-if="sidebar && (hasEvidence || hw.manual || hw.classManual)">
        <template #title>统计说明</template>
        <p v-if="exam?.stats.valid">{{exam.advice}}</p>
        <p v-if="hw.manual || hw.classManual">{{hw.manual?'另有':'本班有'}} {{hw.manual || hw.classManual}} 份人工确认的作业未标注知识点覆盖情况。</p>
        <p>按当前班级名单统计。跨次作答变化不能证明补讲效果。</p>
      </InfoPanel>
    </template>
  </section>
</template>
<style scoped>
.sources{container-type:inline-size;font-size:13px;line-height:1.6;margin:14px 0;color:#25464a;overflow-wrap:anywhere}
.sources h3{font-size:15px;margin:0 0 8px}
.sources p{margin:3px 0}
.signals{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:1px;border:1px solid #dce9e6;background:#dce9e6;border-radius:10px;overflow:hidden}
.signals>div{background:#f6fbfa;padding:9px 12px}
.signals b{color:#096d62}
.signals>div:last-child:nth-child(odd){grid-column:1/-1}
.gap-note{color:#7c5821;font-size:12px}
.sources.supplemental{margin:0;color:#4e5969}
.supplemental .signals{display:block;border:0;background:none;border-radius:0}
.supplemental .signals>div{background:none;padding:0}
.supplemental .signals>div+div{margin-top:12px}
.supplemental .signals b{font-size:15px;color:#20363e}
.supplemental .gap-note{color:#52616d;font-size:13px}
.sources.sidebar{margin:10px 0 0;color:#4e5969}
.exam{padding:12px 14px;background:#f5f8fa;border-radius:10px;font-variant-numeric:tabular-nums}
.exam-heading{display:flex;align-items:center;justify-content:space-between;gap:6px}
.exam strong{display:block;font-size:24px;color:#20363e;margin-top:4px}
.exam .warn,.flag{color:var(--ws-amber)}
.flag{padding:2px 7px;border-radius:6px;background:var(--ws-amber-soft);font-size:12px;font-weight:600}
.sidebar .signals{display:block;border:0;background:none}
.sidebar .signals>div{background:none;padding:12px 0 0}
.sidebar .signals b{color:#20363e}
.sidebar .info-panel{border-top:1px solid #edf0f5;padding-top:6px;margin-top:12px}
@container(max-height:380px){
  .sources.sidebar{margin-top:6px}
  .sidebar .exam{padding-block:8px}
  .sidebar .info-panel{margin-top:6px;padding-top:2px}
}
@container(max-width:380px){.signals{grid-template-columns:1fr}}
</style>
