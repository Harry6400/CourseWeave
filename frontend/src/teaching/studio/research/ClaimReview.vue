<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import type { Ruling } from './types'

const items=defineModel<Ruling[]>({required:true})
const props=defineProps<{nodes:KnowledgeNodeRecord[]}>()
const emit=defineEmits<{save:[]}>()
const fresh=():Ruling=>({topic:'',left:{source:'',claim:''},right:{source:'',claim:''},data:'',observed:'',condition:'',conclusion:'',date:''})
const draft=ref(fresh())
const node=computed(()=>props.nodes.find(n=>n.nodeName===draft.value.topic))
const example=computed(()=>{
  if(/连接|合并|merge/i.test(draft.value.topic))return '行车表 A,1 和 B,1。告警表仅 A,1,甲。按日期连接得到两行，按线路和日期连接得到一行。'
  if(/去重|重复/.test(draft.value.topic))return '同键两条记录 A,1,甲 和 A,1,乙。比较按前两列去重与按整行去重。'
  if(/缺失|空值/.test(draft.value.topic))return '同列放入 0、空字符串与 None，分别观察被识别为缺失的行。'
  return '给出一个正常输入，再只改变一个条件。分别写出两种说法预期的结果和可以区分它们的观测量。'
})
const needed=computed(()=>{
  const r=draft.value
  if(!r.topic.trim())return '先选择要核实的知识点'
  if(![r.left.source,r.left.claim,r.right.source,r.right.claim].every(v=>v.trim()))return '请补齐两条出处和原话'
  if(r.left.claim.trim()===r.right.claim.trim())return '两种说法相同，请明确差异'
  if(!r.data.trim()||!r.observed.trim())return '请写明输入、预测与实测结果'
  if(!r.condition.trim()||!r.conclusion.trim())return '请补齐裁决及适用条件'
  return ''
})
const reference=computed(()=>[node.value?.nodeName,node.value?.sourceLocation].filter(Boolean).join(' · '))
const cited=computed(()=>!!node.value?.sourceQuote && draft.value.left.source===reference.value && draft.value.left.claim===node.value.sourceQuote)
watch(items,()=>{draft.value=fresh()})
function save(){
  const r=draft.value
  if(needed.value)return ElMessage.warning(needed.value)
  items.value.unshift({...r,date:new Date().toISOString()})
  draft.value=fresh()
  emit('save')
}
function quote(){
  const n=node.value
  if(!n?.sourceQuote)return
  draft.value.left=cited.value ? {source:'',claim:''} : {source:reference.value,claim:n.sourceQuote}
}
</script>
<template>
  <section class="sheet">
    <div class="lead">
      <h2>用反例核实两种说法</h2>
      <p>对照教材与模型回答，找一个能让两种预测产生差异的输入。请在独立实验环境运行，保留实际观测与成立条件。</p>
    </div>
    <div class="tools">
      <el-select popper-class="teaching-options" :show-arrow="false" style="max-width:320px" v-model="draft.topic" aria-label="核实知识点" filterable placeholder="核对哪个知识点"><el-option v-for="n in nodes" :key="n.id" :value="n.nodeName"/></el-select>
      <el-button :disabled="!node?.sourceQuote || !cited && (!!draft.left.claim || !!draft.left.source)" @click="quote">{{ cited?'撤销引用':'引用图谱原句' }}</el-button>
      <small v-if="node&&!node.sourceQuote">此知识点暂无引文，可直接填写来源。</small>
    </div>
    <div class="duo section-rule">
      <div class="flow" v-for="(statement,i) in [draft.left,draft.right]" :key="i">
        <h3>{{ i?'说法乙':'说法甲' }}</h3>
        <label class="field">出处<el-input v-model="statement.source" :aria-label="i?'乙的出处':'甲的出处'" :placeholder="i?'模型、版本及回答日期':'教材名称和页码，或文档地址'" maxlength="500"/></label>
        <label class="field">待核实的原话<el-input v-model="statement.claim" :aria-label="i?'说法乙':'说法甲'" type="textarea" :rows="3" maxlength="2000" placeholder="保留原意，去掉个人信息"/></label>
      </div>
    </div>
    <div class="flow section-rule">
      <h3>最小反例</h3>
      <div class="guide">{{ example }} <el-button link type="primary" :disabled="!!draft.data && draft.data!==example" @click="draft.data=draft.data?'':example">{{ draft.data===example?'撤销填入':'以此为起点' }}</el-button></div>
      <div class="fields">
        <label class="field">输入与预测<el-input type="textarea" v-model="draft.data" placeholder="写出输入、控制变量与两种预测" maxlength="2000"/></label>
        <label class="field">实际观测<el-input type="textarea" v-model="draft.observed" placeholder="记录实测结果与复现依据" maxlength="2000"/></label>
        <label class="field">核实结论<el-input v-model="draft.conclusion" placeholder="教师裁决或尚待核实的问题" maxlength="1000"/></label>
        <label class="field">成立条件<el-input v-model="draft.condition" placeholder="库版本、输入限制与适用范围" maxlength="1000"/></label>
      </div>
      <div class="tools">
        <el-button type="primary" :disabled="!!needed" @click="save">保存核实记录</el-button>
        <small role="status">{{ needed || '确认已脱敏后保存到本班记录' }}</small>
      </div>
    </div>
    <h3 v-if="items.length" class="section-rule">本班核实记录</h3>
    <details v-for="(r,i) in items" :key="r.date" class="line">
      <summary>{{ r.topic }} · {{ r.conclusion }} · {{ new Date(r.date).toLocaleDateString() }}</summary>
      <p v-for="s in [r.left,r.right]" :key="s.claim">{{ s.source }}　{{ s.claim }}</p>
      <p>实验　{{ r.data }}<br>实测　{{ r.observed }}<br>条件　{{ r.condition }}</p>
      <el-popconfirm title="移除此条核实记录？" @confirm="items.splice(i,1);emit('save')"><template #reference><el-button link>移除</el-button></template></el-popconfirm>
    </details>
  </section>
</template>
