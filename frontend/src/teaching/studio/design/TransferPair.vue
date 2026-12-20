<script setup lang="ts">
import { computed } from 'vue'
import { exercise, pairError, stages } from './rules'
import type { DesignPlan } from './types'

const t=defineModel<DesignPlan['transfer']>({required:true})
const error=computed(()=>pairError(t.value))
const original=computed(()=>exercise(t.value,0))
const variant=computed(()=>exercise(t.value,1))
const locked=computed(()=>t.value.results.some(Boolean))
const marks=['未完成','部分完成','独立完成']
const change=computed(()=>{
  const [a,b]=[t.value.results[3],t.value.results[4]].map(r=>marks.indexOf(r))
  if(a<0||b<0)return '请补齐空白档和迁移题表现。'
  return a>b?'换情境后表现下降，请核对列名映射和算法选择。':a<b?'变式表现提高，请追问关键步骤。':'两次表现一致，可再换数据验证。'
})
function reset(){
  t.value.results=['','','','','']
  t.value.alias=''
}
</script>

<template>
  <p>共用算法、数据规模和重复键分布。难度由教师复核。两题均假设已导入 pandas 为 pd。</p>
  <el-radio-group v-model="t.algorithm" :disabled="locked">
    <el-radio v-for="a in ['双键内连接','双键去重']" :key="a" :value="a">{{ a }}</el-radio>
  </el-radio-group>
  <div class="pair">
    <div v-for="i in ([0,1] as const)" :key="i">
      <h3>{{ i?'迁移题 B':'练习 A' }}</h3>
      <el-input v-model="t.scenes[i]" maxlength="30" placeholder="业务情境" :disabled="locked"/>
      <el-input v-for="j in [2*i,2*i+1]" :key="j" v-model="t.columns[j]" maxlength="30" :placeholder="'列名 '+(j%2+1)" :disabled="locked"/>
    </div>
  </div>
  <div v-if="error" class="note warning">{{ error }}</div>
  <template v-else>
    <h3>逐隐提示 · 练习 A</h3>
    <el-radio-group v-model="t.level" size="small">
      <el-radio-button v-for="(s,i) in stages" :key="s" :value="i">{{ s }}</el-radio-button>
    </el-radio-group>
    <div class="note">{{ original.task }}</div>
    <p>{{ t.level===3?'空白档仅保留独立作答要求，请勿填写答案。':'留空沿用模板。自定义提示需在改题后重新核对。' }}</p>
    <el-input :key="t.level" v-model="t.hints[t.level]" type="textarea" :rows="3" :disabled="locked" maxlength="1000" :placeholder="original.hints[t.level] || '独立作答'"/>
    <pre v-if="t.hints[t.level] || original.hints[t.level]" class="note">{{ t.hints[t.level] || original.hints[t.level] }}</pre>
    <el-button v-if="t.level<3" link type="primary" @click="t.level++">撤至{{ stages[t.level+1] }}</el-button>
    <h3>独立验证 · 迁移题 B</h3>
    <div class="note">{{ variant.task }}</div>
    <p>记录同一匿名代号的表现。保存后可归档留存。录入后锁定题对与提示。</p>
    <div class="tools">
      <el-input v-model="t.alias" maxlength="30" placeholder="匿名代号" :disabled="locked" style="width:150px"/>
      <el-popconfirm title="清空本次对照，解锁题对与提示？" @confirm="reset">
        <template #reference><el-button v-show="locked" link>清空对照</el-button></template>
      </el-popconfirm>
    </div>
    <div v-for="(s,i) in [...stages,'迁移 B']" :key="s" class="line">
      {{ s }}　<el-radio-group v-model="t.results[i]" size="small" :disabled="!t.alias.trim()">
        <el-radio-button v-for="m in marks" :key="m" :value="m">{{ m }}</el-radio-button>
      </el-radio-group>
    </div>
    <p>{{ change }}</p>
  </template>
</template>
<style scoped>
.el-input{margin-bottom:6px}
</style>
