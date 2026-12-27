<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import ReviewWorkspace from '../review/ReviewWorkspace.vue'
import { studio, downloadJson } from '../../api/studio'
import { explain, lecture, scanCsv, type Report } from './checks'

const props=defineProps<{courseId:number;classId:number}>()
const notes=ref(''),trace=ref(''),verified=ref(false),repaired=ref(false)
const check=computed(()=>lecture(notes.value))
const error=computed(()=>explain(trace.value))
const reports=ref<Report[]>([]),busy=ref(false),warning=ref('')
const panel=ref('讲义复现')
const present=computed(()=>!!(notes.value.trim() || trace.value.trim() || reports.value.length))
const before=shallowRef<{notes:string; trace:string; reports:Report[]; verified:boolean; repaired:boolean}>()
let revision=0
watch(notes,()=>verified.value=false,{flush:'sync'})
watch(trace,()=>repaired.value=false,{flush:'sync'})
function clear(){
  revision++
  notes.value=trace.value=warning.value=''
  reports.value=[]
  before.value=undefined
  busy.value=false
}
watch(()=>[props.courseId,props.classId],clear)
onBeforeUnmount(()=>revision++)
function undo(){
  const prior=before.value
  if(!prior)return
  clear()
  notes.value=prior.notes
  trace.value=prior.trace
  reports.value=prior.reports
  verified.value=prior.verified
  repaired.value=prior.repaired
}
function sample(){
  if(before.value||busy.value)return
  before.value={notes:notes.value,trace:trace.value,reports:reports.value,verified:verified.value,repaired:repaired.value}
  warning.value=''
  verified.value=repaired.value=false
  notes.value='Python 3.11 · pandas==2.1\n>>> import pandas as pd\n>>> df = pd.DataFrame({"线路":["A"]})\n>>> print(df.append(df).shape)\n(2, 1)'
  trace.value='Traceback (most recent call last):\n  File "lesson.py", line 4\n    print(df["线路 "])\nKeyError: \'线路 \''
  reports.value=[scanCsv('学号,线路,备注\nS001,A,demo@example.test')]
}
async function inspect(event:Event){
  const input=event.target as HTMLInputElement
  const file=input.files?.[0]
  input.value=''
  if(!file)return
  const id=++revision
  warning.value=''
  reports.value=[]
  busy.value=true
  try{
    if(file.size>1000000)throw Error()
    let result:Report[]
    if(/\.xlsx$/i.test(file.name)){
      result=(await studio(props.courseId,props.classId).inspectWorkbook(file)).data
    }else if(/\.csv$/i.test(file.name)){
      result=[scanCsv(new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer()))]
    }else throw Error()
    if(id===revision)reports.value=result
  }catch{
    if(id===revision)warning.value='未完成检查，请核对大小、格式或编码后重试。'
  }finally{
    if(id===revision)busy.value=false
  }
}
function save(){
  downloadJson('材料预检',{示例数:check.value.examples.length,静态提示:notes.value.trim()?check.value.risks:[],
    教师已复现:verified.value,独立修复变式:repaired.value,遮盖表:reports.value})
}
</script>

<template>
  <ReviewWorkspace label="材料预检工具" :items="['讲义复现','英文报错定位','数据集遮盖预览']" v-model="panel">
    <template #actions>
      <el-button v-if="!before" :disabled="busy" @click="sample">载入合成样例</el-button>
      <el-button v-else :disabled="busy" @click="undo">撤销载入样例</el-button>
      <el-button :disabled="!present && !busy && !warning" @click="clear">清空本页</el-button>
      <el-button type="primary" :disabled="busy || !present" @click="save">导出脱敏报告</el-button>
    </template>
    <div v-if="before" class="caution demo" role="status">三项均已载入合成样例，导出前请核对。撤销可恢复载入前的内容。</div>
    <template v-if="panel==='讲义复现'">
      <div class="lead">
        <h2>检查示例能否复现</h2>
        <p>在浏览器识别导入模块、版本和预期输出，不运行代码。需要教师在指定实验环境中实际复现。</p>
      </div>
      <div class="duo">
        <div class="flow">
          <label class="field">Python 讲义片段
            <el-input v-model="notes" aria-label="Python 讲义片段" type="textarea" :rows="10" maxlength="20000" show-word-limit
              placeholder="粘贴带有 >>> 的示例，或用“预期输出：”分隔代码与结果。"/>
          </label>
          <div v-if="notes.trim()" class="soft">导入模块　{{ check.packages.join('、') || '未识别' }}<br>版本线索　{{ check.versions.join('、') || '未识别' }}</div>
        </div>
        <div class="flow">
          <div class="spread"><h3>复现前先核对</h3>
            <small v-if="notes.trim()" role="status">{{ check.examples.length }} 段示例 · {{ check.risks.length }} 条提示</small>
          </div>
          <div v-if="!notes.trim()" class="blank">
            <b>还没有讲义内容</b>
            <p>粘贴一段示例，或载入合成样例查看旧版接口、文件读取和输出缺失等提示。</p>
          </div>
          <template v-else>
            <ul class="caution" v-if="check.risks.length"><li v-for="risk in check.risks" :key="risk">{{ risk }}</li></ul>
            <div class="guide" v-else>静态检查未命中规则，仍需运行并核对输出。</div>
            <div class="examples" tabindex="0" aria-label="提取的代码与预期输出">
              <div v-for="(e,i) in check.examples" :key="i">
                <small>示例 {{ i+1 }}</small><pre>{{ e.code }}</pre>
                <small>预期输出　{{ e.output || '未提供' }}</small>
              </div>
            </div>
            <el-checkbox v-model="verified">我已在隔离环境运行并核对输出，可复现</el-checkbox>
            <small>修改讲义会重置复现确认。</small>
          </template>
        </div>
      </div>
    </template>
    <template v-else-if="panel==='英文报错定位'">
      <div class="lead">
        <h2>从最后一帧定位问题</h2>
        <p>保留原始英文异常，对照触发语句核实原因，再换一处条件让学生独立修复。文本只在本页解析。</p>
      </div>
      <div class="duo">
        <label class="field">Python Traceback（脱敏）
          <el-input v-model="trace" type="textarea" aria-label="Python Traceback" :rows="10" maxlength="20000" show-word-limit placeholder="粘贴完整报错，包含触发代码与异常名。请先移除本机路径、账户及个人信息。"/>
        </label>
        <div class="flow">
          <h3>定位与追问</h3>
          <template v-if="error">
            <div><b>{{ error.line ? '第 '+error.line+' 行' : '未识别行号' }}</b>
              <pre>{{ error.source || '请补充触发代码' }}<br>{{ error.message }}</pre>
            </div>
            <div class="guide"><b>先排查</b><p>{{ error.guide[0] }}</p><b>再追问</b><p>{{ error.guide[1] }}</p></div>
            <el-checkbox v-model="repaired">学生已独立修复相邻变式</el-checkbox>
            <small>修改报错内容会重置修复确认。</small>
          </template>
          <p v-else-if="trace.trim()" class="caution" role="status">未找到以 Error 结尾的 Python 异常名，请补充完整报错。</p>
          <div v-else class="blank">粘贴报错，或载入合成样例查看列名空格引发的 KeyError。</div>
        </div>
      </div>
    </template>
    <template v-else>
      <div class="lead">
        <h2>分发前检查数据集</h2>
        <p>预览中遮盖所有非空值，只保留列号与规则提示。未命中规则的内容仍需人工核对。</p>
      </div>
      <div class="duo">
        <div class="flow">
          <h3>选择一份文件</h3>
          <div class="guide">UTF-8 CSV 仅在浏览器检查。XLSX 发送至本机教学后端检查，包含隐藏工作表。两者均不送模型。</div>
          <input data-teaching-field aria-label="检查数据集" type="file" accept=".csv,.xlsx" :disabled="busy" @change="inspect">
          <small>文件不超过 1 MB，每行最多 128 列。</small>
          <span role="status" :class="warning?'hold':'soft'">{{ busy?'检查中…':warning }}</span>
        </div>
        <div class="flow">
          <div class="spread"><h3>遮盖预览</h3><small v-if="reports.length">{{ reports.length }} 张表 · 隐藏 {{ reports.filter(r=>r.hidden).length }} 张</small></div>
          <div v-if="!reports.length" class="blank">检查后按表列出字段、样本和疑似公式等线索。请在原文件复核并移除不应分发的内容。</div>
          <article v-for="(report,i) in reports" :key="i">
            <strong>表 {{ i+1 }} · {{ report.rows }} 行</strong>
            <p v-if="report.hidden" class="caution">隐藏表，请移除或核对。</p>
            <p :class="{hold:report.flags.length}">{{ report.flags.join('，') || '未命中规则' }}</p>
            <pre>{{ report.preview.join('\n') }}</pre>
          </article>
          <small v-if="reports.length">最多显示前 5 行、8 列。••• 表示非空值，— 表示空值。</small>
        </div>
      </div>
    </template>
    <div class="section-rule spread">
      <small>报告仅含示例数、静态提示、教师确认和遮盖表，不含讲义、报错或原始数据。</small>
      <span class="soft" role="status">本页已提供 {{ [!!notes.trim(),!!trace.trim(),!!reports.length].filter(Boolean).length }} / 3 类材料</span>
    </div>
  </ReviewWorkspace>
</template>

<style scoped>
.demo{margin-bottom:16px}
.examples{max-height:270px;overflow:auto;padding-right:6px}
.examples>div+div{margin-top:12px;border-top:1px solid var(--rule);padding-top:12px}
pre{font:13px/1.65 Consolas,monospace;white-space:pre-wrap;overflow-wrap:anywhere;background:var(--wash);padding:12px 14px;border-radius:10px;margin:5px 0}
ul.caution{margin:0;padding-left:32px}
article+article{padding-top:10px;border-top:1px solid var(--rule)}
</style>
