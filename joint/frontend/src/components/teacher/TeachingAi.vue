<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick } from '@element-plus/icons-vue'
import request from '../../api/request'
import { connected, showConnection } from '../../stores/portable'

const url='/api/teacher/portable-ai'
const key=ref(''), warning=ref(''), busy=ref(false), host=ref('')
onMounted(async()=>{
  try{
    const status=await request.get<unknown,{data:{active:boolean,host:string}}>(url)
    connected.value=status.data.active
    host.value=status.data.host
  }catch{warning.value="无法读取连接状态，请刷新页面重试"}
})
async function save(){
  if(busy.value||!host.value)return
  busy.value=true
  warning.value=''
  try{
    if(connected.value)await request.delete(url,{skipGlobalErrorMessage:true})
    else await request.post(url,{key:key.value.trim()},{skipGlobalErrorMessage:true})
    connected.value=!connected.value
    key.value=''
    showConnection.value=false
    ElMessage.success(connected.value?'AI 已连接，可以开始批改':'AI 已断开')
  }catch(e){
    warning.value=e instanceof Error?e.message:'未能连接，请稍后再试'
  }finally{busy.value=false}
}
</script>
<template>
  <button class="ai-action" type="button" @click="showConnection=true">
    <el-icon><MagicStick/></el-icon>{{connected?'AI 已连接':'连接 AI'}}
  </button>
  <el-dialog v-model="showConnection" :title="connected?'AI 已连接':'连接 AI'" width="408px" append-to-body align-center
    :close-on-click-modal="!busy" :close-on-press-escape="!busy" :show-close="!busy" @closed="key='';warning=''">
    <div class="connect">
      <p v-if="connected">本次运行可使用 AI 批改、补练和答疑。教师核对后再采用建议。关闭文枢后连接自动结束。</p>
      <template v-else>
        <label for="dify-key">课程 AI 服务 · Dify 应用密钥</label>
        <el-input id="dify-key" v-model="key" type="password" autocomplete="off" placeholder="粘贴课程负责人提供的 API Key"
         :disabled="busy" @keyup.enter="key.trim()&&save()"/>
        <p>请向课程负责人获取密钥，无需登录 Dify 或安装 WorkBuddy。仅本次运行有效。使用 AI 时，相关作答和材料会发往 {{host}}，请使用演示数据。</p>
      </template>
      <p v-if="warning" role="alert">{{warning}}</p>
    </div>
    <template #footer>
      <el-button text :disabled="busy" @click="showConnection=false">{{connected?'关闭':'稍后再说'}}</el-button>
      <el-button :type="connected?'default':'primary'" :loading="busy" :disabled="!connected&&(!host||!key.trim())" @click="save">{{connected?'断开连接':'连接'}}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.ai-action{display:inline-flex;align-items:center;gap:5px;white-space:nowrap;border:0;border-radius:9px;color:#076c5e;background:#e5f5ef;line-height:1.5;font-family:inherit;font-size:14px;font-weight:600;padding:8px 11px;cursor:pointer}
.ai-action:hover{background:#d4eee5}
.connect label{display:block;font-size:14px;margin-bottom:8px;font-weight:600;color:#284442}
.connect p{margin:10px 0 0;font-size:13px;color:#506664;line-height:1.65}
.connect [role=alert]{color:#a43521}
@media(max-width:600px){.ai-action{padding:6px;font-size:13px}.ai-action i{display:none}}
</style>
