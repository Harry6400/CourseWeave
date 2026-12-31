<script setup lang="ts">
import WorkspaceHeading from '../../components/shared/WorkspaceHeading.vue'
import { teaching } from '../../stores/teaching'
import { ref,onMounted } from 'vue'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Plus, Refresh, CopyDocument } from '@element-plus/icons-vue'
import { assistant,get,post } from '../../api/teaching'
import request from '../../api/request'
import { portable } from '../../stores/portable'

interface KeyRow {
  id:number
  createdAt:string
  expiresAt:string|null
  grant:{level?:number;classIds?:number[];recent?:{at:string;operation:string}[];label:string;preview:boolean;suffix?:string;lastUsedAt?:string;disabled?:boolean}
}
const levels=['','基础只读','辅助备课','智能教学','深度分析']
const descriptions=['','查课表、图谱和资源目录。','增加组卷与补练预览，等待教师确认。','增加班级学情、课堂反馈、作业统计、历史试卷与题库题干，可自主命题。','增加学生名单、个人成绩、已评分考试答卷和已提交作业正文，可设计个性化补练。']
const roomName=(id:number)=>teaching.classes.find(c=>c.id===id)?.className||'#'+id
const audit=ref<KeyRow>()
const ops:Record<string,string>={context:'课程与图谱',preview:'提交预览',status:'查询回执',resources:'资源目录',roster:'班级名单',class:'班级学情',student:'个人学情',bank:'题库',history:'试卷历史'}
const opName=(s:string)=>s.replace(/^[a-z]+/,x=>ops[x]||x)
function resetScope(){consent.value=false;hours.value=level.value>=3?24:0}
const api=assistant+'/grants'
const rows=ref<KeyRow[]>([])
const busy=ref(false),loading=ref(false),failed=ref(false),open=ref(false)
const label=ref('Agent'),level=ref(1),rooms=ref<number[]>([]),hours=ref(0),consent=ref(false),secret=ref('')
const date=(v?:string)=>v?v.replace('T',' ').slice(0,19):'尚未使用'
const url=location.origin+'/wenshu-cli.zip'
async function load(){
  loading.value=true
  try{rows.value=await get<KeyRow[]>(api);failed.value=false}
  catch{failed.value=true}
  finally{loading.value=false}
}
onMounted(load)
async function copy(value:string){
  try{await navigator.clipboard.writeText(value);ElMessage.success('已复制')}
  catch{ElMessage.warning('浏览器未允许复制，请手动复制')}
}
function create(){
  label.value='Agent'
  level.value=1;rooms.value=[];hours.value=0;consent.value=false
  secret.value=''
  open.value=true
}
async function issue(){
  if(busy.value||!label.value.trim()||secret.value||(level.value>=3&&!rooms.value.length)||(level.value===4&&!consent.value))return
  busy.value=true
  try{
    const result=await post<{token:string}>(api,{label:label.value.trim(),hours:hours.value,level:level.value,classIds:rooms.value,previewOnly:level.value>=2,drafts:false})
    secret.value=result.token
    await load()
  }finally{busy.value=false}
}
async function change(row:KeyRow,remove=false){
  if(busy.value)return
  const action=remove?'撤销':row.grant.disabled?'启用':'停用'
  const note=remove?'撤销后无法恢复，使用此密钥的设备和待确认预览将失效。':row.grant.disabled?'使用此密钥的设备将恢复访问。':'使用此密钥的设备将暂停访问，可随时重新启用。'
  if(!await ElMessageBox.confirm(note,action+'「'+row.grant.label+'」？',{confirmButtonText:action,cancelButtonText:'取消'}).then(()=>true,()=>false))return
  busy.value=true
  try{
    if(remove)await request.delete(api+'/'+row.id)
    else await post(api+'/'+row.id+'/state',{enabled:!!row.grant.disabled})
    ElMessage.success('已'+action)
    await load()
  }finally{busy.value=false}
}
const windows = /Windows/i.test(navigator.userAgent)
const terminal = windows ? 'PowerShell' : '终端'
const local = location.protocol==='http:' && ['localhost','127.0.0.1'].includes(location.hostname)
const port = location.port || '80'
const install = windows
  ? `curl.exe --noproxy 127.0.0.1 -fsS http://127.0.0.1:${port}/install.py | python -I - ${port}`
  : `curl --noproxy 127.0.0.1 -fsS http://127.0.0.1:${port}/install.py | python3 -I - ${port}`
const instructions = [
  '请帮我接入文枢，保持本机文枢服务运行，使用 Python 3.10 或更高版本。',
  local ? `1. 在本机${terminal}执行以下命令安装 CLI：\n${install}` :
    `1. 从 ${url} 下载 CLI，解压到固定目录，在该目录运行 python agent.py config。`,
  '2. 按输出添加名为 wenshu 的本地 MCP 连接器。',
  local ? '3. 在本机终端运行安装结果中的 login 命令，由我输入密钥。再用输出中的 status 命令检查连接。' :
    '3. 在本机终端运行 python wenshu.py login，由我输入密钥。再运行 python wenshu.py status 检查连接。',
  '请勿在聊天中索取或记录密钥，也不要发布任务。'
].join('\n')
</script>
<template>
  <section class="keys">
    <WorkspaceHeading title="外部 Agent">
      <div class="tools">
        <el-button type="primary" :icon="Plus" @click="create">新建密钥</el-button>
        <el-button :icon="Refresh" :loading="loading" :disabled="busy" @click="load">刷新</el-button>
      </div>
    </WorkspaceHeading>
    <div class="workspace-card panel">
      <p>仅在接入外部 Agent 时创建文枢密钥。内置智能批改和答疑可直接使用。</p>
      <div v-if="failed" role="alert">读取密钥失败，请刷新重试。</div>
      <div v-else v-loading="loading">
        <div v-if="rows.length" class="key-row labels"><span>名称与密钥</span><span>访问权限</span><span>最近使用</span><span>创建时间</span><span>状态</span><span>操作</span></div>
        <div v-for="r in rows" :key="r.id" class="key-row item">
          <div><b>{{r.grant.label}}</b><small>{{r.grant.suffix?'cw_••••'+r.grant.suffix:'旧密钥 #'+r.id}}</small></div>
          <div>{{levels[r.grant.level??(r.grant.preview?2:1)]}}<small>{{r.grant.classIds?.length?r.grant.classIds.map(roomName).join('、'):'全部开放班'}}</small><small>{{r.expiresAt?date(r.expiresAt)+' 到期':'长期有效'}}</small></div>
          <div><span class="mobile">最近使用　</span>{{date(r.grant.lastUsedAt)}}<br><el-button data-intent="view" link type="primary" @click="audit=r">调用记录</el-button></div>
          <div><span class="mobile">创建时间　</span>{{date(r.createdAt)}}</div>
          <span :class="{active:!r.grant.disabled}">{{r.grant.disabled?'已停用':'已启用'}}</span>
          <div><el-button :data-intent="r.grant.disabled?undefined:'edit'" link type="primary" :disabled="busy" @click="change(r)">{{r.grant.disabled?'启用':'停用'}}</el-button>
            <el-button link type="danger" :disabled="busy" @click="change(r,true)">撤销</el-button></div>
        </div>
        <p v-if="!rows.length&&!loading" class="empty">暂无密钥。首次接入 Agent 时，点击「新建密钥」。</p>
      </div>
    </div>
    <section class="workspace-card panel setup">
      <h2>接入 Agent</h2>
      <p>复制安装说明交给支持本地 MCP 的 Agent，或自行在本机{{terminal}}安装（需 Python 3.10+）。密钥只在终端登录时输入。</p>
      <p v-if="portable">也可双击文枢目录里的 AGENT.cmd，输入密钥后把生成的配置添加到 Agent。</p>
      <div class="tools">
        <el-popover placement="top-start" :trigger="['hover','focus']" :enterable="true" :hide-after="320"
          width="min(450px, 92vw)" title="给 Agent 的安装说明">
          <template #reference><el-button data-intent="copy" @click="copy(instructions)">复制安装说明</el-button></template>
          <div class="install-text" tabindex="0">{{instructions}}</div>
        </el-popover>
        <el-button data-intent="copy" v-if="local" type="primary" :icon="CopyDocument" @click="copy(install)">复制安装命令</el-button>
        <a :href="url" download>下载 ZIP</a>
      </div>
      <code v-if="local" class="install-text command" tabindex="0">{{install}}</code>
      <p v-if="local" class="next">保持文枢运行。安装后按终端提示添加 MCP 配置，再运行 login 和 status 命令。</p>
    </section>
    <el-dialog class="editor-dialog" append-to-body :model-value="!!audit" @close="audit=undefined" title="最近 20 次成功调用" width="min(460px,94vw)">
      <p v-if="!audit?.grant.recent?.length">暂无记录</p>
      <p v-for="(item,i) in audit?.grant.recent?.slice().reverse()" :key="i">{{date(item.at)}}　{{opName(item.operation)}}</p>
    </el-dialog>
    <el-dialog class="editor-dialog" v-model="open" append-to-body :title="secret?'保存 API 密钥':'新建 API 密钥'" width="min(520px,94vw)"
      :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy" @closed="secret=''">
      <div class="key-form" v-if="secret">
        <p>完整密钥只显示这一次。请复制到本机 CLI 的登录提示中，切勿发到聊天或写进连接器配置。</p>
        <el-input :model-value="secret" readonly type="password" show-password aria-label="新建的 API 密钥"/>
      </div>
      <el-form v-else label-position="top" @submit.prevent="issue">
        <el-form-item label="名称"><el-input v-model="label" maxlength="60" :disabled="busy"/></el-form-item>
        <el-form-item label="访问权限">
          <el-radio-group class="scope" v-model="level" :disabled="busy" @change="resetScope">
            <el-radio v-for="i in 4" :key="i" :value="i">{{levels[i]}}</el-radio>
          </el-radio-group>
          <div class="key-form" aria-live="polite">{{descriptions[level]}}各档均不能发布任务或改分。</div>
        </el-form-item>
        <el-form-item label="授权教学班" :required="level>=3">
          <el-select v-model="rooms" multiple :disabled="busy" :placeholder="level>=3?'请选择一个或多个教学班':'默认全部开放班'">
            <el-option v-for="r in teaching.classes.filter(c=>c.status==='OPEN')" :key="r.id" :value="r.id" :label="r.className+' · '+r.semester"/>
          </el-select>
        </el-form-item>
        <el-form-item label="有效期">
          <el-radio-group v-model="hours" :disabled="busy"><el-radio v-for="h in [1,24,168,0]" :key="h" :value="h">{{h===0?'长期':h===168?'7 天':h+' 小时'}}</el-radio></el-radio-group>
        </el-form-item>
        <el-checkbox v-if="level===4" class="consent" v-model="consent" :disabled="busy">我已获授权，允许外部助手处理所选班级的个人学习数据</el-checkbox>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" @click="open=false">{{secret?'完成':'取消'}}</el-button>
        <el-button data-intent="copy" v-if="secret" type="primary" @click="copy(secret)">复制密钥</el-button>
        <el-button v-else type="primary" :disabled="!label.trim()||(level>=3&&!rooms.length)||(level===4&&!consent)" :loading="busy" @click="issue">创建密钥</el-button>
      </template>
    </el-dialog>
  </section>
</template>
<style scoped>
.install-text{white-space:pre-wrap;overflow-wrap:anywhere;user-select:text;cursor:text;line-height:1.7;max-height:max(84px, calc(50dvh - 100px));overflow:auto;color:#344e53}
.command{display:block;background:#f5f8f9;border-radius:6px;padding:10px 12px;margin-top:12px;font-size:13px}
.setup .next{font-size:13px;margin-bottom:0}
.scope{display:grid;grid-template-columns:1fr 1fr;width:100%}.consent{height:auto}.consent :deep(.el-checkbox__label){white-space:normal;line-height:1.6}.keys{box-sizing:border-box;width:100%;color:#213f43;line-height:1.6;font-size:14px;container-type:inline-size}
h2,p{margin:0}h2{font-size:16px}
p,.key-form{color:#53696e;line-height:1.75;margin:6px 0 12px}
.panel{padding:20px;margin:18px 0}
.tools,.tools a{display:flex;align-items:center;gap:8px;flex-wrap:wrap}.tools a{margin-left:10px;color:#076e63;text-decoration:none}
.tools .el-button{margin:0}
.key-row{display:grid;grid-template-columns:1.2fr 1fr 1.25fr 1.25fr .65fr 104px;gap:14px;align-items:center;padding:16px 12px;border-bottom:1px solid #e8eeee;overflow-wrap:anywhere}
.labels{background:#f5f8f9;color:#53696e;border:0;padding-block:10px;margin-top:18px}
small{display:block;color:#627478;font-size:13px}.active{color:#057460}.mobile{display:none}
.empty{text-align:center;padding:26px 0 6px}.setup p{max-width:65em}
@container(max-width:880px){
  .labels{display:none}.mobile{display:inline;color:#627478}
  .item{grid-template-columns:1fr 1fr;padding:16px 0;gap:9px}
  .item>div:nth-child(3),.item>div:nth-child(4){grid-column:1/-1}
  .panel{padding:14px}
}
</style>
