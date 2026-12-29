<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick } from '@element-plus/icons-vue'
import request from '../../api/request'
import { connected, showConnection, sceneStatus } from '../../stores/portable'

const url='/api/teacher/portable-ai'
const features = { CATALOG:'大纲识别', GRAPH:'课件构图', PAPER:'智能组卷', HOMEWORK:'作业初评', EXAM:'主观题初评', RECOMMENDATION:'学习建议', CHAT:'课程答疑' }
type Mode='course'|'school'|'personal'|'off'
interface Status {
  active:boolean
  host:string
  model:string
  mode:Mode
  courseAvailable:boolean
  courseHost:string
  schoolHost:string
  message:string
  schoolAvailable:boolean
  scenes:Record<string,boolean>
}
const key=ref(''), warning=ref(''), busy=ref(false), consent=ref(false)
const status=ref<Status>(), choice=ref<Mode>('off')
const label=computed(()=>{
  if(!status.value)return warning.value?'AI 状态未知':'检查 AI'
  if(status.value.mode==='off')return '连接 AI'
  if(!connected.value)return 'AI 不可用'
  return Object.values(status.value.scenes).every(Boolean)?'AI 已连接':'AI 部分可用'
})
const external=computed(()=>choice.value!=='off')
const host=computed(()=>choice.value==='course'?status.value?.courseHost:choice.value==='school'?status.value?.schoolHost:'api.openai.com')
const owner={course:'课程服务',school:'学校 Dify',personal:'个人 OpenAI',off:'关闭'}
const canSave=computed(()=>status.value && !busy.value && choice.value!==status.value.mode &&
  (!external.value || (consent.value && host.value && (choice.value!=='personal'||key.value.trim()))))
function clear(){key.value='';consent.value=false}
watch(choice,clear)
async function refresh(){
  if(busy.value)return
  busy.value=true
  warning.value=''
  try{
    const res=await request.get<unknown,{data:Status}>(url,{skipGlobalErrorMessage:true})
    status.value=res.data
    connected.value=res.data.active
    sceneStatus.value=res.data.scenes
    choice.value=res.data.mode
    clear()
  }catch{
    status.value=undefined
    connected.value=false
    sceneStatus.value={}
    warning.value='无法读取 AI 状态，请重新检查。'
  }finally{busy.value=false}
}
onMounted(refresh)
watch(showConnection,open=>{if(open)void refresh();else clear()})
async function save(){
  if(!canSave.value)return
  busy.value=true
  warning.value=''
  try{
    if(choice.value==='off')await request.delete(url,{skipGlobalErrorMessage:true})
    else await request.post(url,{mode:choice.value,confirm:consent.value,key:choice.value==='personal'?key.value.trim():undefined},{skipGlobalErrorMessage:true})
    clear()
    busy.value=false
    await refresh()
    if(status.value)ElMessage.success('已更新当前登录的 AI 设置')
  }catch(e){
    warning.value=e instanceof Error?e.message:'未能连接，请稍后再试'
  }finally{busy.value=false}
}
</script>
<template>
  <button class="ai-action" type="button" @click="showConnection=true">
    <el-icon><MagicStick/></el-icon>{{label}}
  </button>
  <el-dialog v-model="showConnection" title="教学 AI" width="526px" append-to-body align-center
    :close-on-click-modal="!busy" :close-on-press-escape="!busy" :show-close="!busy">
    <div class="connect" :aria-busy="busy">
      <template v-if="status">
        <section class="current">
          <strong>{{status.mode==='off'?'AI 已关闭':label}}</strong>
          <p v-if="status.mode==='off'">当前登录未启用 AI，可手动备课、规则组卷和人工批改。</p>
          <template v-else>
            <p>{{owner[status.mode]}} · {{status.host}} · {{status.model}}</p>
            <p v-if="status.message" role="alert">{{status.message}}</p>
            <p>生成时使用{{owner[status.mode]}}的额度，相关材料将发送至所选服务。请仅使用获准发送的资料。</p>
          </template>
        </section>
        <template v-if="status.mode!=='off'">
          <div class="features">
            <span v-for="(name,id) in features" :key="id" :class="{missing:!status.scenes[id]}">
              <i aria-hidden="true"/>{{name}}<small>{{status.scenes[id]?'可用':'不可用'}}</small>
            </span>
          </div>
          <p>状态检查不生成内容。补练与报告分析共用答疑服务。学生只使用课程统一配置，不继承教师的个人密钥。</p>
        </template>
        <h3>本次登录使用</h3>
        <el-radio-group v-model="choice" :disabled="busy" aria-label="AI 服务来源">
          <el-radio v-if="status.courseAvailable" value="course">课程 GPT</el-radio>
          <el-radio v-if="status.schoolAvailable" value="school">学校 Dify</el-radio>
          <el-radio value="personal">个人 GPT</el-radio>
          <el-radio value="off">关闭</el-radio>
        </el-radio-group>
        <template v-if="external && choice!==status.mode">
          <p v-if="!host">服务地址无效，请联系部署人员。</p>
          <template v-else>
            <p>使用时会将相关材料和作答发往 {{host}}。{{choice==='school'?'模型由学校应用指定。':'使用 GPT-6 Luna。'}}</p>
            <el-input v-if="choice==='personal'" v-model="key" type="password" autocomplete="off" aria-label="个人 OpenAI API Key"
              placeholder="OpenAI API Key · 仅本次登录使用" :disabled="busy"/>
            <el-checkbox v-model="consent" :disabled="busy">同意发送材料并使用{{owner[choice]}}的模型额度</el-checkbox>
          </template>
        </template>
      </template>
      <p v-if="warning" role="alert">{{warning}}</p>
    </div>
    <template #footer>
      <el-button text :disabled="busy" @click="refresh">重新检查</el-button>
      <el-button :disabled="busy" @click="showConnection=false">关闭窗口</el-button>
      <el-button v-if="status && choice!==status.mode" type="primary" :loading="busy" :disabled="!canSave" @click="save">{{choice==='off'?'关闭 AI':'确认连接'}}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.current{background:#eff8f5;padding:14px 16px;border-radius:8px;color:#095e52}
.current strong{font-size:16px}
.features{display:grid;grid-template-columns:1fr 1fr;gap:10px 24px;margin:16px 0}
.features span{display:flex;align-items:center;gap:7px;color:#243e41}
.features small{color:#126e60;margin-left:auto;font-size:13px}
.features i{background:#128572;width:6px;height:6px;border-radius:50%}
.features .missing small{color:#995411}
.features .missing i{background:#bb701c}
.connect h3{margin:16px 0 4px;border-top:1px solid #dfe9e8;padding-top:15px;font-size:14px;color:#234240}
.connect .el-radio{margin-right:18px}
.connect .el-input{margin:10px 0 4px}
.connect :deep(.el-checkbox__label){white-space:normal}
@media(max-width:440px){.features{grid-template-columns:1fr;gap:7px}}
.ai-action{display:inline-flex;align-items:center;gap:5px;white-space:nowrap;border:0;border-radius:9px;color:#076c5e;background:#e5f5ef;line-height:1.5;font-family:inherit;font-size:14px;font-weight:600;padding:8px 11px;cursor:pointer}
.ai-action:hover{background:#d4eee5}
.connect label{display:block;font-size:14px;margin-bottom:8px;font-weight:600;color:#284442}
.connect p{margin:10px 0 0;font-size:13px;color:#506664;line-height:1.65}
.connect [role=alert]{color:#a43521}
@media(max-width:600px){.ai-action{padding:6px;font-size:13px}.ai-action i{display:none}}
</style>
