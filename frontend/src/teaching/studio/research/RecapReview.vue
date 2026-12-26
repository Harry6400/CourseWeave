<script setup lang="ts">
import { ref, computed, watch, onBeforeUnmount, nextTick } from 'vue'
import RecordBar from '../review/RecordBar.vue'
import { ElMessage } from 'element-plus'
import type { KnowledgeNodeRecord } from '../../api/knowledge'
import { reflect, type Suggestion } from './compare'
import { categories, type Memo } from './types'
const items=defineModel<Memo[]>({required:true})
const props=defineProps<{nodes:KnowledgeNodeRecord[];planned:number[]}>()
const emit=defineEmits<{save:[]}>()
const raw=ref(''), permission=ref(false), planned=ref<number[]>([...props.planned])
const suggestions=ref<Suggestion[]>([])
const selected=computed(()=>suggestions.value.filter(r=>r.selected))
const pending=computed(()=>items.value.filter(m=>!m.done).length)
const complete=computed(()=>selected.value.filter(s=>s.next.trim()).length)
const counts=computed(()=>categories.map((c): [string,number]=>[c,suggestions.value.filter(s=>s.kind===c).length]))
const kind=ref(''),message=ref(''),reading=ref(false)
const results=ref<HTMLElement>()
const visible=computed(()=>suggestions.value.filter(r=>!kind.value || r.kind===kind.value))
const ideas={
  '计划内':'用一组新输入检查学生能否独立解释这一步。',
  '临时补充':'核对与目标的关系，再决定是否纳入下节课。',
  '推迟':'下节课先补讲，再请学生用反例检验。',
  '待确认':'核对课堂笔记与同义说法，再决定是否补讲。'
}
let revision=0
function clear(){
  revision++
  reading.value=false
  permission.value=false
  raw.value=''
  suggestions.value=[]
  message.value=kind.value=''
}
watch(permission,allowed=>{if(!allowed)clear()},{flush:'sync'})
watch([raw,planned,()=>props.nodes],()=>{
  if(suggestions.value.length)message.value='核对依据有变化，请重新对照。'
  suggestions.value=[]
  kind.value=''
},{deep:true})
watch(()=>props.planned,ids=>{if(!raw.value)planned.value=[...ids]},{deep:true})
watch(items,()=>{clear();planned.value=[...props.planned]})
onBeforeUnmount(()=>revision++)
async function read(event:Event){
  const input=event.target as HTMLInputElement
  const file=input.files?.[0]
  input.value=''
  if(!file||!permission.value)return
  if(file.size>1000000)return ElMessage.warning('请将转写分段，单份不超过 1 MB')
  const current=++revision
  reading.value=true
  try{
    const text=await file.text()
    if(current!==revision||!permission.value)return
    if(text.length>250000)return ElMessage.warning('请将内容拆成每段 25 万字以内')
    raw.value=text
  }catch{
    if(current===revision)message.value='文件读取失败，请检查编码或改为粘贴文本。'
  }finally{if(current===revision)reading.value=false}
}
function run(){
  if(!permission.value)return
  try{
    suggestions.value=reflect(raw.value,props.nodes,planned.value)
    message.value=suggestions.value.length?'':'图谱中没有可核对的知识点。'
    nextTick(()=>results.value?.focus())
  }catch(e){ElMessage.warning((e as Error).message)}
}
function commit(){
  if(!selected.value.length||selected.value.some(s=>!s.next.trim()))return ElMessage.warning('请勾选要保留的条目并填写下一课安排')
  const date=new Date().toISOString()
  const next=selected.value.map(({topic,kind,origin,next})=>({topic,kind,origin,next:next.trim(),done:false,date}))
  items.value.unshift(...next)
  clear()
  message.value='已加入 '+next.length+' 项下一课备忘，转写已清空。'
  emit('save')
}
</script>
<template>
  <section class="sheet">
    <div class="lead">
      <h2>从课堂转写整理下一课</h2>
      <p>按图谱原词找第一次提及的位置。未匹配可能来自同义词或转写误差，提到过也不能证明已经学会。</p>
    </div>
    <div class="duo">
      <div class="flow">
        <label class="field">原计划讲授的知识点
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="planned" multiple filterable aria-label="课堂计划知识点" placeholder="这节课原本要讲什么" collapse-tags collapse-tags-tooltip :max-collapse-tags="4">
            <el-option v-for="n in nodes" :key="n.id" :label="n.nodeName" :value="n.id"/>
          </el-select>
        </label>
        <div class="tools">
          <el-checkbox v-model="permission">我已获准使用本次脱敏转写</el-checkbox>
          <input data-teaching-field type="file" aria-label="转写文件" :disabled="!permission||reading" accept=".txt,.srt,.vtt" @change="read"/>
        </div>
        <label class="field">课堂转写
          <el-input v-model="raw" :disabled="!permission||reading" type="textarea" aria-label="课堂转写" :rows="5" placeholder="粘贴脱敏文本或选择 UTF-8 的 TXT、SRT、VTT 文件。单份不超过 1 MB。" maxlength="250000"/>
        </label>
        <small>内容只在本页处理。撤销许可会清空转写，编辑计划或转写会重置未确认的条目。</small>
        <div class="tools">
          <el-button type="primary" :loading="reading" :disabled="!permission||!planned.length||!raw.trim()||!!suggestions.length" @click="run">在本页对照</el-button>
          <el-button :disabled="!permission&&!raw" @click="clear">清空转写</el-button>
          <small v-if="!planned.length">先选择计划知识点</small>
        </div>
        <div v-if="message" role="status" class="guide">{{ message }}</div>
      </div>
      <div class="flow">
        <div class="spread">
          <h3>下一课备忘</h3>
          <small>待办 {{ pending }} · 已完成 {{ items.length-pending }}</small>
        </div>
        <div v-if="!items.length" class="blank"><b>还没有安排</b><p>对照后，勾选需要补讲、澄清或复测的条目，写下下一课的具体安排。仅保存勾选的安排、知识点、归类和位置。</p></div>
        <div v-else class="memos">
          <div v-for="(m,i) in items" class="line" :key="m.date+m.topic+i">
            <el-checkbox v-model="m.done" @change="emit('save')">{{ m.topic }} · {{ m.kind }} · {{ m.origin }}</el-checkbox>
            <p :class="{done:m.done}">{{ m.next }}</p>
            <div class="spread">
              <small>{{ new Date(m.date).toLocaleDateString() }}</small>
              <el-popconfirm title="移除这项下一课备忘？" @confirm="items.splice(i,1);emit('save')">
                <template #reference><el-button link>移除</el-button></template>
              </el-popconfirm>
            </div>
          </div>
        </div>
      </div>
    </div>
    <div v-if="suggestions.length" class="section-rule">
      <div class="spread">
        <h3 ref="results" tabindex="-1">逐项核对 · {{ suggestions.length }} 条</h3>
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="kind" clearable aria-label="按课堂归类筛选" placeholder="全部类别" style="width:160px">
          <el-option v-for="v in categories" :key="v" :value="v"/>
        </el-select>
      </div>
      <RecordBar label="当前课堂归类" :parts="counts"/>
      <p>按当前归类统计，含计划外的临时补充。归类可改，勾选后再填写下一课安排。</p>
      <p v-if="!visible.length" role="status">当前分类暂无条目。<el-button link @click="kind=''">查看全部</el-button></p>
      <div class="line" v-for="(row,i) in visible" :key="row.topic+i">
        <div class="spread">
          <div class="tools"><el-checkbox v-model="row.selected">{{ row.topic }}</el-checkbox><small>{{ row.origin }}</small></div>
          <el-select popper-class="teaching-options" :show-arrow="false" v-model="row.kind" :aria-label="row.topic+'的课堂归类'" style="width:138px" @change="kind=''">
            <el-option v-for="v in categories" :key="v" :value="v"/>
          </el-select>
        </div>
        <p>{{ row.excerpt || '请核对教师笔记或其他称呼。' }}</p>
        <div v-if="row.selected" class="tools">
          <el-input v-model="row.next" :aria-label="row.topic+'的下一课安排'" maxlength="500" placeholder="下节课补讲、复测或澄清什么？" style="flex:1 1 270px"/>
          <el-button :disabled="!!row.next && row.next!==ideas[row.kind]" link type="primary" @click="row.next=row.next?'':ideas[row.kind]">{{ row.next===ideas[row.kind]?'撤销填入':'填入建议' }}</el-button>
        </div>
      </div>
      <div class="tools section-rule">
        <el-button type="primary" :disabled="!selected.length||complete!==selected.length" @click="commit">确认 {{ selected.length }} 项并清空转写</el-button>
        <small role="status">所有类别共选 {{ selected.length }} 项，已填写 {{ complete }} 项</small>
        <el-button v-if="kind&&selected.length" link @click="kind=''">检查全部已选项</el-button>
      </div>
    </div>
  </section>
</template>
<style scoped>
.memos{max-height:345px;overflow:auto;padding:0 6px 0 2px}
.done{text-decoration:line-through}
.records{margin:14px 0}
</style>
