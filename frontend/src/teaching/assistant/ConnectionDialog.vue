<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { assistant, problem, moment, type Grant } from './api'
const open = defineModel<boolean>({ required: true })
const props = defineProps<{ courseId: number; courseName: string }>()
const grants = ref<Grant[]>([])
const form = ref({ label: '本机备课助手', hours: 1, drafts: false })
const token = ref('')
const issuedId = ref<number>()
const message = ref('')
const error = ref('')
const busy = ref(false)
let seq = 0
function reset() {
  seq++
  token.value = message.value = error.value = ''
  form.value = { label: '本机备课助手', hours: 1, drafts: false }
  issuedId.value = undefined
  busy.value = false
  grants.value = []
}
watch([open, () => props.courseId], ([v]) => {reset(); if(v) void run('list')})
onBeforeUnmount(reset)
async function run(action: 'issue'|'revoke'|'list', id?: number) {
  if (busy.value) return
  const turn = ++seq
  if (action === 'revoke') {
    try { await ElMessageBox.confirm('撤销后此连接不能再查课程或送审，已有草稿仍由你管理。','撤销此连接？',
      {confirmButtonText:'撤销连接',cancelButtonText:'取消'}) } catch { return }
  }
  if (turn !== seq) return
  const api = assistant(props.courseId)
  busy.value = true
  error.value = message.value = ''
  try {
    if (action === 'issue') {
      const result = await api.issue(form.value)
      if (seq !== turn) return
      token.value = result.token
      issuedId.value = result.grant.id
    }
    if (action === 'revoke' && id) {
      await api.revoke(id)
      if (seq !== turn) return
      if (id === issuedId.value) token.value = ''
      message.value = '已撤销连接'
    }
    const data = await api.grants()
    if (seq === turn) grants.value = data
  } catch (err) {
    if (seq === turn) error.value = problem(err)
  } finally {
    if (seq === turn) busy.value = false
  }
}
async function copy() {
  try { await navigator.clipboard.writeText(token.value);message.value='已复制，使用后请清空剪贴板。' }
  catch { message.value='请手动选中授权码复制。' }
}
const ended = (g: Grant) => !!g.revokedAt || Date.parse(g.expiresAt) <= Date.now()
</script>
<template>
  <el-dialog v-model="open" title="连接本机助手" width="min(600px,94vw)" class="review-modal"
             :close-on-click-modal="false" destroy-on-close>
    <div class="grant">
      <strong>{{ courseName }}</strong>
      <p>允许读取本课的班级名称、正式知识点、日程、资料版号和你明确共享的偏好。名单、作答和教师答案不在范围内。</p>
      <p class="ws-warn">当前为本机演示身份，仅使用合成资料。授权码不是模型密钥，请勿放进对话、项目文件或截图。</p>
      <template v-if="!token">
        <div class="ws-grid">
          <label>连接名称<el-input v-model="form.label" maxlength="60" /></label>
          <label>有效期<select v-model.number="form.hours"><option :value="1">1 小时</option><option :value="24">1 天</option><option :value="168">7 天</option></select></label>
        </div>
        <el-checkbox v-model="form.drafts">允许送审草稿和读取本连接送审状态</el-checkbox>
        <div class="ws-actions"><el-button type="primary" :disabled="!form.label.trim()" :loading="busy" @click="run('issue')">
          {{ form.drafts ? '创建送审连接' : '创建只读连接' }}</el-button><span>不授予发布、改分或审批权限。</span></div>
      </template>
      <template v-else>
        <label>只显示这一次的授权码<el-input type="password" show-password readonly aria-label="一次性显示的课程授权码" :model-value="token" /></label>
        <div class="ws-actions"><el-button type="primary" @click="copy">复制授权码</el-button>
          <el-button @click="token='';message=''">收起并清除本页副本</el-button></div>
      </template>
      <div v-if="error" class="ws-warn" role="alert">{{ error }}</div>
      <span v-if="message" role="status" class="teal">{{ message }}</span>
      <details class="ws-details">
        <summary>如何在本机连接 CLI 或 MCP</summary>
        <p>在单独提供的「文枢CLI」目录临时设置 WENSHU_TOKEN。CLI 默认连接演示端口 18121。按仓库说明启动时，请将 WENSHU_BASE_URL 设为本次登录的后端地址，教学版用 http://127.0.0.1:8080，联合版用 http://127.0.0.1:8081。</p>
        <code>python3 wenshu.py context</code>
        <p>接入支持 stdio 的助手时，在启动进程中传入同一变量。添加 --allow-drafts 才提供送审工具，教师仍需逐份核对。</p>
        <code>python3 wenshu.py mcp</code>
      </details>
      <div class="ws-title"><h3>本课的连接</h3><button class="ws-link" :disabled="busy" @click="run('list')">刷新</button></div>
      <div class="grant-row" v-for="g in grants" :key="g.id">
        <div><b>{{ g.label }}</b><small>{{ g.drafts ? '查阅与送审' : '只读' }} · {{ moment(g.expiresAt) }} 到期</small></div>
        <small v-if="ended(g)">{{ g.revokedAt ? '已撤销' : '已到期' }}</small>
        <el-button v-else text type="danger" :disabled="busy" @click="run('revoke',g.id)">撤销</el-button>
      </div>
      <span v-if="!busy && !grants.length">还没有创建连接。</span>
    </div>
  </el-dialog>
</template>
<style scoped>
.grant {display:grid; gap:10px; line-height:1.65}
.grant p { margin:0; }
.grant-row {display:flex; justify-content:space-between; gap:14px; align-items:center; border-top:1px solid #dfe5f3; padding-top:10px }
.grant-row small {display:block}
.grant-row b {overflow-wrap:anywhere}
code { display:block; padding:7px 10px; margin-block:8px; background:#eff4fd; font-size:13px }
</style>
