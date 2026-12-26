<script setup lang="ts">
import { ref, computed, watch, onUnmounted } from 'vue'
import { oralCard, oralStep, reasons } from './rules'
import type { DesignPlan } from './types'

defineProps<{topics:string[]}>()
const card=defineModel<DesignPlan['oral']>({required:true})
const selected=ref('')
const left=ref(90), running=ref(false)
const step=computed(()=>oralStep(card.value.reason))
let timer:number|undefined, prepared=0
function stop(){
  clearInterval(timer)
  running.value=false
}
onUnmounted(stop)
watch(card,()=>{stop();left.value=90;prepared=0;selected.value=''})
function generate(){
  Object.assign(card.value,{topic:selected.value,questions:oralCard(selected.value),seconds:0,reason:'',outcome:''})
  left.value=90
  prepared=Date.now()
}
function start(){
  const now=Date.now()
  if(prepared){
    card.value.seconds=Math.min(86400,Math.round((now-prepared)/1000))
    prepared=0
  }
  running.value=true
  left.value=90
  card.value.reason=''
  card.value.outcome=''
  timer=window.setInterval(()=>{
    left.value=Math.max(0,90-Math.floor((Date.now()-now)/1000))
    if(!left.value)stop()
  },250)
}
</script>
<template>
  <p>准备时间从制卡计到首次开始，可手动修正。重试只保留最近一次判断。</p>
  <div class="tools">
    <el-select popper-class="teaching-options" :show-arrow="false" v-model="selected" placeholder="选择本次任务关联的知识点" style="max-width:260px" :disabled="running">
      <el-option v-for="topic in topics" :key="topic" :value="topic"/>
    </el-select>
    <el-popconfirm v-if="card.questions.length" title="替换原卡片及判断？" @confirm="generate">
      <template #reference><el-button :disabled="!topics.includes(selected)||running">重新制卡</el-button></template>
    </el-popconfirm>
    <el-button v-else :disabled="!topics.includes(selected)" @click="generate">生成口试卡</el-button>
  </div>
  <template v-if="card.questions.length">
    <p v-if="!topics.includes(card.topic)" class="note warning">原知识点已移除，请重新关联或制卡。</p>
    <h3>{{ card.topic }} · {{ left ? '剩余 '+left+' 秒' : '时间到' }}</h3>
    <div class="tools">
      <el-button v-if="running" @click="stop">结束</el-button>
      <el-button v-else type="primary" :disabled="!topics.includes(card.topic)||card.questions.some(q=>!q.trim())" @click="start">开始新一轮</el-button>
      准备（秒）<el-input-number :model-value="card.seconds" :min="0" :max="86400" :precision="0" @update:model-value="(v:number|undefined|null)=>{prepared=0;card.seconds=v||0}"/>
    </div>
    <div class="note">首问 · 30 秒　{{ card.questions[0] }}</div>
    <el-radio-group v-model="card.reason" @change="card.outcome=''">
      <el-radio v-for="r in reasons" :key="r" :value="r">{{ r }}</el-radio>
    </el-radio-group>
    <div v-if="step" class="note">追问 · 40 秒　{{ card.questions[step] }}<br>收尾 · 20 秒　{{ card.questions[4] }}</div>
    <el-select popper-class="teaching-options" :show-arrow="false" v-if="step" v-model="card.outcome" :value-on-clear="''" placeholder="这次追问能否区分误解？" clearable>
      <el-option v-for="o in ['能够区分','未能区分','待复核']" :key="o" :value="o"/>
    </el-select>
    <details><summary>编辑问题与分支</summary>
      <label v-for="(label,i) in ['首问',...reasons,'收尾']" :key="label">{{ label }}
        <el-input v-model="card.questions[i]" type="textarea" maxlength="1000" @input="card.outcome=''"/>
      </label>
    </details>
  </template>
</template>
<style scoped>
summary{margin:10px 0;cursor:pointer}
</style>
