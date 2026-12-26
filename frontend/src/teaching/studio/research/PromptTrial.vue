<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { studio } from '../../api/studio'
import GraphImportDialog from '../../components/GraphImportDialog.vue'
import { measure } from './compare'
import type { Sample, Research, Run, Measure } from './types'

const lab=defineModel<Research>({required:true})
const props=defineProps<{api:ReturnType<typeof studio>;courseId:number}>()
const emit=defineEmits<{save:[];refresh:[]}>()
const index=ref<number>()
const title=ref(''), text=ref(''), goals=ref('')
const candidate=ref(''), first=ref(''), second=ref('')
const busy=ref(false), result=ref<Run>(), open=ref(false)
const sample=computed(()=>index.value==null?undefined:lab.value.samples[index.value])
const sampleNames=computed(()=>[...new Set(goals.value.split(/[,，、\n]/).map(s=>s.trim()).filter(Boolean))])
const rows=computed(()=>result.value?[result.value.old,result.value.next]:[])
const ratio=(r:Measure)=>r.quotes+'/'+r.nodes+' · '+Math.round(100*r.quotes/r.nodes)+'%'
const safeToApply=computed(()=>result.value&&!result.value.next.cycles.length&&!result.value.next.badCitations.length)
const configured=computed(()=>!!sample.value && candidate.value.trim()!==lab.value.active)
let generation=0
onBeforeUnmount(()=>generation++)
function clear(){
  generation++
  result.value=undefined
  first.value=''
  second.value=''
}
watch([sample,candidate],clear,{flush:'sync'})
watch([first,second],()=>{result.value=undefined},{flush:'sync'})
function add(){
  if(!text.value.trim()||!title.value.trim()||!sampleNames.value.length||sampleNames.value.length>30||sampleNames.value.some(n=>n.length>128))
    return ElMessage.warning('请填写样例名、脱敏正文与 1 到 30 个预期知识点')
  if(lab.value.samples.length>=12)return ElMessage.warning('样例已达 12 份，请整理后再添加')
  if(lab.value.samples.some(s=>s.title===title.value.trim()))return ElMessage.warning('样例重名')
  lab.value.samples.unshift({title:title.value.trim(),text:text.value.trim(),expected:sampleNames.value})
  index.value=0
  title.value=text.value=goals.value=''
  emit('save')
}
function compare(live=false){
  const current=sample.value
  if(!current||candidate.value.trim()===lab.value.active)return ElMessage.warning('请选择样例并设置不同的候选侧重')
  try{
    const old=measure(current,first.value), next=measure(current,second.value)
    result.value={sample:{...current,expected:[...current.expected]},date:new Date().toISOString(),live,
      before:lab.value.active,after:candidate.value.trim(),old,next}
  }catch(e){ElMessage.warning(e instanceof SyntaxError?'输出并非有效的图谱 JSON，请核对格式。':(e as Error).message)}
}
function demo(){
  if(lab.value.samples.length>=12)return ElMessage.info('请先整理样例')
  const title='演示 · 两列匹配'
  const prompt='保留连接键定义，引用具体操作。'
  const row:Sample={title,expected:['文件读取','多键连接'],text:'文件读取使用 read_csv。\n多键连接使用线路与日期。'}
  let i=lab.value.samples.findIndex(s=>s.title===title&&s.text===row.text)
  if(i<0){lab.value.samples.push(row);i=lab.value.samples.length-1}
  index.value=i
  candidate.value=lab.value.active===prompt?'按输入与操作分开提取。':prompt
  const one={code:'K1',name:'文件读取',sourceIndex:1,quote:'文件读取使用 read_csv。'}
  first.value=JSON.stringify({nodes:[{...one,quote:'错误引文'}],edges:[]})
  second.value=JSON.stringify({nodes:[one,{code:'K2',name:'多键连接',sourceIndex:2,quote:'多键连接使用线路与日期。'}],
    edges:[{sourceCode:'K1',targetCode:'K2',relationType:'PREREQUISITE'}]})
  compare()
}
async function generate(){
  const s=sample.value
  if(!s||candidate.value.trim()===lab.value.active)return ElMessage.warning('请选择样例并设置不同的候选侧重')
  const before=lab.value.active,after=candidate.value.trim()
  const message=['会请求两次配置的模型，可能产生供应商费用。仅发送课程名称、以下正文及两组教学侧重。',s.text,before||'系统默认',after||'系统默认'].join('\n')
  const current=++generation
  if(!await ElMessageBox.confirm(message,'确认发送脱敏样例',{confirmButtonText:'请求两次',cancelButtonText:'取消',type:'warning'}).then(()=>true,()=>false))return
  if(current!==generation)return
  busy.value=true
  try{
    const res=await props.api.trial(s.text,before,after)
    if(current!==generation || before!==lab.value.active)return
    first.value=res.data.before
    second.value=res.data.after
    compare(true)
  }finally{busy.value=false}
}
function record(adopt:boolean){
  if(!result.value||adopt&&!safeToApply.value)return
  if(lab.value.history.length>=30)return ElMessage.warning('请先导出备份并整理历史记录')
  lab.value.history.unshift(JSON.parse(JSON.stringify(result.value)))
  if(adopt){
    lab.value.previous=lab.value.active
    lab.value.active=result.value.after
    clear()
  }else result.value=undefined
  emit('save')
}
function rollback(){
  if(lab.value.previous===null)return
  lab.value.active=lab.value.previous
  lab.value.previous=null
  clear()
  emit('save')
}
</script>
<template>
  <section class="sheet" v-loading="busy">
    <div class="lead">
      <h2>图谱提取对照实验</h2>
      <p>用同一份材料比较两种教学侧重，检查引文、漏点和关系环。采纳只改变本班从这里发起的预览，确认导入后全课共享。</p>
    </div>
    <div class="guide spread">
      <div><b>当前侧重</b>　{{ lab.active||'系统默认' }}</div>
      <div class="tools">
        <el-button @click="open=true">使用当前侧重生成预览</el-button>
        <el-button v-if="lab.previous!==null" @click="rollback">撤回到上一配置</el-button>
      </div>
    </div>
    <div class="spread section-rule">
      <h3>选择对照材料</h3>
      <el-button v-if="!first&&!second" @click="demo">载入离线演示</el-button>
      <el-popconfirm v-else title="载入演示会替换当前两份输出，继续吗？" @confirm="demo">
        <template #reference><el-button>载入离线演示</el-button></template>
      </el-popconfirm>
    </div>
    <p v-if="!lab.samples.length">暂无教师核准的样例。可先载入合成材料和两份预设输出，在本页对照，无需调用模型。</p>
    <details class="samples">
      <summary>维护教师核准的样例 · {{ lab.samples.length }} / 12</summary>
      <div class="flow">
        <div class="fields">
          <label class="field">样例名<el-input v-model="title" maxlength="80" placeholder="样例名"/></label>
          <label class="field">预期知识点<el-input v-model="goals" placeholder="最多 30 个，用逗号隔开"/></label>
        </div>
        <label class="field">脱敏正文<el-input v-model="text" type="textarea" :rows="4" maxlength="4000" placeholder="按非空行从第 1 段编号。"/></label>
        <div><el-button :disabled="!title.trim()||!text.trim()||!sampleNames.length" @click="add">已核对，保存样例</el-button></div>
        <div v-for="(s,i) in lab.samples" :key="i" class="spread">
          <span>{{ s.title }} · {{ s.expected.join('、') }}</span>
          <el-popconfirm title="移除样例并清空当前对照输出？" @confirm="index=undefined;lab.samples.splice(i,1);emit('save')">
            <template #reference><el-button link>移除</el-button></template>
          </el-popconfirm>
        </div>
      </div>
    </details>
    <div class="fields">
      <label class="field">核准样例
        <el-select popper-class="teaching-options" :show-arrow="false" v-model="index" aria-label="核准样例" placeholder="选择相同的测试材料">
          <el-option v-for="(s,i) in lab.samples" :key="i" :label="s.title" :value="i"/>
        </el-select>
      </label>
      <label class="field">候选教学侧重<el-input v-model="candidate" maxlength="500" placeholder="留空使用系统默认"/></label>
    </div>
    <template v-if="sample">
      <div class="material">{{ sample.text }}<br><b>应覆盖</b>　{{ sample.expected.join('、') }}</div>
      <small class="hold" v-if="!configured">候选与当前侧重相同，请修改后对照。</small>
      <small v-else>更换样例或教学侧重会重置两份输出。修改输出后需重新对比。</small>
      <details class="samples" :open="!result">
        <summary>输入两份图谱 JSON</summary>
        <div class="fields">
          <label class="field">当前输出<el-input v-model="first" type="textarea" :rows="4" placeholder="当前配置的原始图谱 JSON"/></label>
          <label class="field">候选输出<el-input v-model="second" type="textarea" :rows="4" placeholder="候选配置的原始图谱 JSON"/></label>
        </div>
        <p>每个节点需 name、code、sourceIndex 和 quote。原始输出不入库。使用已配置模型会请求两次，需先确认发送内容。</p>
        <div class="tools">
          <el-button type="primary" :disabled="!configured||!first.trim()||!second.trim()" @click="compare()">本地对比两份输出</el-button>
          <el-button :disabled="!configured" @click="generate">使用已配置模型试验</el-button>
        </div>
      </details>
    </template>
    <div v-if="result" class="section-rule flow">
      <div>
        <h3>对照结果 · {{ result.live?'在线运行':'导入或演示输出' }}</h3>
        <p>引文符合率按各自节点数统计，仅检查所标段落是否包含原句，语义仍需人工复核。</p>
      </div>
      <div class="duo">
        <div v-for="(r,i) in rows" :key="i">
          <div class="spread"><strong>{{ i?'候选':'当前' }} · 引文符合率</strong><b class="count">{{ ratio(r) }}</b></div>
          <progress :aria-label="i?'候选引文符合数':'当前引文符合数'" :value="r.quotes" :max="r.nodes"/>
          <dl>
            <dt>引文待修</dt><dd :class="{hold:r.badCitations.length}">{{ r.badCitations.join('、')||'无' }}</dd>
            <dt>漏点</dt><dd :class="{hold:r.missing.length}">{{ r.missing.join('、')||'无' }}</dd>
            <dt>额外节点</dt><dd>{{ r.extra.join('、')||'无' }}</dd>
            <dt>先修或包含环</dt><dd :class="{hold:r.cycles.length}">{{ r.cycles.join('、')||'未发现' }}</dd>
          </dl>
          <label class="tools">教师实际修订数
            <el-input-number v-model="r.edits" :value-on-clear="0" :min="0" :max="999" :precision="0" size="small" :aria-label="i?'候选修订数':'当前修订数'"/>
          </label>
        </div>
      </div>
      <div v-if="!safeToApply" class="caution">候选存在引文或关系环问题。可保存结果，请先核实问题再采用。</div>
      <div class="tools">
        <el-button @click="record(false)">保存结果</el-button>
        <el-button :disabled="!safeToApply" type="primary" @click="record(true)">已核对，保存并采用候选</el-button>
        <small>可撤回到上一配置，已确认导入的图谱不受影响。</small>
      </div>
    </div>
    <h3 v-if="lab.history.length" class="section-rule">对照历史 · {{ lab.history.length }} / 30</h3>
    <details v-for="(r,i) in lab.history" :key="r.date" class="line">
      <summary>{{ r.sample.title }} · {{ r.live?'在线':'手工或演示' }} · {{ new Date(r.date).toLocaleString() }} · 需补点 {{ r.old.missing.length }} → {{ r.next.missing.length }}</summary>
      <p>配置　{{ r.before||'默认' }} → {{ r.after||'默认' }}<br>引文　{{ ratio(r.old) }} → {{ ratio(r.next) }}<br>修订　{{ r.old.edits }} → {{ r.next.edits }}<br>成环　{{ r.old.cycles.join('、')||'未发现' }} → {{ r.next.cycles.join('、')||'未发现' }}</p>
      <el-popconfirm title="只移除历史记录，当前配置保持不变。继续吗？" @confirm="lab.history.splice(i,1);emit('save')">
        <template #reference><el-button link>移除历史记录</el-button></template>
      </el-popconfirm>
    </details>
    <GraphImportDialog v-model="open" :course-id="courseId" :guidance="lab.active" @confirmed="emit('refresh')"/>
  </section>
</template>
<style scoped>
.samples{margin:14px 0}
.material{margin:12px 0;padding:10px 14px;background:var(--wash);border-radius:12px;white-space:pre-wrap}
dl{display:grid;grid-template-columns:7em minmax(0,1fr);margin:12px 0;gap:5px}
dt{color:var(--muted)}
dd{margin:0}
progress{margin-top:10px}
</style>
