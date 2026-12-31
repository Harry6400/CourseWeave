<script setup lang="ts">
import ContextNote from '../shared/ContextNote.vue'
import { watch, computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Delete } from '@element-plus/icons-vue'
import { saveWeights, type Weight, type Book } from '../../api/gradebook'
import { errorText } from '../../api/gradeActions'
import { refreshTeaching } from '../../stores/teaching'
import { pct, checkWeights } from './gradeLabels'

const props=defineProps<{book:Book}>()
const emit=defineEmits<{ saved:[book:Book] }>()
const rows=ref<Weight[]>([])
const saving=ref(false),error=ref('')
const result=computed(()=>checkWeights(rows.value))
function fill(weights:Weight[]) {
  rows.value=weights.map(w=>({...w,taskCount:props.book.weights.find(v=>v.label===w.label)?.taskCount || 0}))
  error.value=''
}
watch(()=>props.book,book=>fill(book.weights),{immediate:true})
async function save() {
  if (saving.value || result.value.error) return
  saving.value=true
  error.value=''
  try {
    const data=await saveWeights(props.book.classId,rows.value.map(r=>({label:r.label.trim(),value:r.value})),props.book.version)
    if (data.classId!==props.book.classId) return
    emit('saved',data)
    ElMessage.success('成绩组成已保存，已按新权重重新计算。')
    try {await refreshTeaching()} catch {ElMessage.warning('配置已保存，教学班信息刷新失败。')}
  } catch(e){error.value=errorText(e)}
  finally{saving.value=false}
}
</script>
<template>
  <section class="weight-editor">
    <div class="sc-head">
      <h2>{{ book.className }} · 成绩组成</h2>
      <el-button link type="primary" :icon="Plus" :disabled="saving" @click="rows.push({label:'',value:0})">添加组成</el-button>
    </div>
    <ContextNote class="scope">各项按累计得分与累计满分之比计分。关联任务后不可改名。调整权重会重算阶段成绩和总评，原始得分不变。</ContextNote>
    <el-empty v-if="!rows.length" description="请添加成绩组成" :image-size="64"/>
    <div class="weights">
      <div class="weight" v-for="(row,index) in rows" :key="index">
        <div class="component-name">
          <strong v-if="row.taskCount">{{row.label}}</strong>
          <el-input v-else v-model="row.label" aria-label="组成名称" maxlength="40" placeholder="组成名称" :disabled="saving"/>
          <small>关联 {{row.taskCount || 0}} 个任务</small>
        </div>
        <div>
          <span>当前权重 {{pct(book.weights.find(w=>w.label===row.label)?.value)}}</span>
          <el-progress aria-label="新权重" :percentage="Math.max(0,Math.min(100,row.value||0))" :show-text="false"/>
        </div>
        <label>新权重（%）
          <el-input-number v-model="row.value" :aria-label="row.label+'权重'" :precision="2" :disabled="saving" :step="1"/>
        </label>
        <el-button :disabled="!!row.taskCount || saving" link type="danger" :icon="Delete" :aria-label="'删除'+row.label" @click="rows.splice(index,1)"/>
      </div>
    </div>
    <div class="total"><strong>合计　{{pct(result.total)}}</strong><span role="alert">{{ result.error || error }}</span>
      <div><el-button :disabled="saving" @click="fill(book.defaults)">恢复默认</el-button>
        <el-button type="primary" :loading="saving" :disabled="!!result.error" @click="save">保存配置</el-button>
      </div>
    </div>
  </section>
</template>
<style scoped>
.weight-editor{width:100%;min-width:0;container-type:inline-size}
.weight { display:grid; grid-template-columns:minmax(120px,1fr) minmax(150px,2fr) auto auto; align-items:center; gap:10px 4%; padding:18px 0; border-bottom:1px solid #e9eef3; color:#526478; font-size:14px }
.component-name { display:grid; gap:4px; overflow-wrap:anywhere }
.component-name strong { font-size:16px; color:#20363e }
.component-name small { font-size:13px }
.weight .el-progress { margin-top:8px }
.weight label { display:flex; align-items:center; flex-wrap:wrap; gap:6px }
.weight .el-button { min-height:32px; min-width:32px }
@container(max-width:680px) {
  .weight { grid-template-columns:1fr auto }
  .weight>div:nth-child(2) { grid-column:1/-1 }
  .weight>.el-button { grid-area:1/2 }
  .weight label { grid-column:1/-1 }
}
.weight-editor :deep(.el-input-number){width:min(100%,150px)}
.total{display:flex;align-items:center;gap:16px;flex-wrap:wrap;margin-top:22px}
.total > div{margin-left:auto}
.total span{color:#b3482c;font-size:14px}
.scope{margin:12px 0}
</style>
