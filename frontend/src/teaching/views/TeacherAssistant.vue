<script setup lang="ts">
import { computed, defineAsyncComponent, ref } from 'vue'
import { ArrowLeft, Check, Clock, Connection, Document, EditPen, Files, Link, Plus, Refresh, Search, Tickets, Upload } from '@element-plus/icons-vue'
import PageContext from '../components/PageContext.vue'
import { useReviewDesk } from '../assistant/useReviewDesk'
import { kinds, moment, states, tasks, type Kind } from '../assistant/api'
import { isPython } from '../course'
import Topics from '../assistant/Topics.vue'
import PaperReview from '../assistant/PaperReview.vue'
import CourseReview from '../assistant/CourseReview.vue'
import ConnectionDialog from '../assistant/ConnectionDialog.vue'
import Counterexample from '../assistant/Counterexample.vue'
import Feedback from '../assistant/Feedback.vue'
import '../assistant/desk.css'

const GraphImportDialog = defineAsyncComponent(()=>import('../components/GraphImportDialog.vue'))
const {
  courses,course,graph,classes,nodes,rows,visible,classId,view,search,head,item,draft,hasMore,hasResults,
  reason,error,busy,ready,editable,dirty,warning,stale,active,room,task,connect,newDialog,newClass,newKind,
  packet,brief,showPacket,historical,showOld,importProblem,file,construct,
  setClass,setCourse,refresh,more,show,newItem,begin,variant,mountNew,importFile,save,sync,prepare,exportPacket,history,constructGraph,constructed,
}=useReviewDesk()
const icons={ PAPER:Tickets,TASK:EditPen,MEMO:Clock,COURSE:Files }
const verbs={ CREATE:'建稿',SAVE:'保存',FORGET:'清除',APPROVE:'采用',ARCHIVE:'归档',REOPEN:'重新审阅' }
const kindNote: Record<Kind,string> = {
  TASK:'从正式知识点出发，设计作业、阅读、视频、考试或签到。',
  COURSE:'对照大纲查缺口，选出本期材料后再构图。',
  PAPER:'逐题核对题源、答案、分值与覆盖范围。',
  MEMO:'记录适用于本班的教学经验，由你决定是否共享。',
}
const pending = computed(()=>rows.value.filter(h=>h.state==='PENDING' && (!classId.value||classId.value===h.classId)).length)
const note = computed(()=> [course.value?.courseName,graph.value?'图谱 V'+graph.value.graphVersion:''].filter(Boolean).join(' · '))
const detail = ref(false)
function addProblem(text: string) {
  if (!draft.value) return
  draft.value.description = (draft.value.description.trim()+'\n'+text).trim()
}
</script>

<template>
  <main class="review-space" :class="{reading:active && draft}">
    <PageContext title="备课审阅" :note="note" :loading="busy && !ready" />
    <div class="commands">
      <div class="ws-actions">
        <select aria-label="切换课程" :value="course?.id || 0" :disabled="busy" @change="setCourse(Number(($event.target as HTMLSelectElement).value));($event.target as HTMLSelectElement).value=String(course?.id||0)">
          <option v-if="!course" value="0" disabled>选择课程</option>
          <option v-for="c in courses" :key="c.id" :value="c.id">{{ c.courseName }}</option>
        </select>
        <select v-if="ready" aria-label="筛选教学班" :value="classId" :disabled="busy" @change="setClass(Number(($event.target as HTMLSelectElement).value));($event.target as HTMLSelectElement).value=String(classId)">
          <option :value="0">全部教学班</option>
          <option v-for="c in course?.classes" :key="c.id" :value="c.id">{{ c.className }}</option>
        </select>
        <button class="icon-btn" :disabled="busy" aria-label="刷新审阅列表" title="刷新审阅列表" @click="refresh()"><el-icon><Refresh/></el-icon></button>
      </div>
      <div class="ws-actions" v-if="ready">
        <el-button :icon="Connection" :disabled="busy" @click="connect=true">连接助手</el-button>
        <el-button type="primary" :icon="Plus" :disabled="busy || !classes.length" @click="newItem">新建或导入</el-button>
      </div>
    </div>
    <div v-if="error" class="desk-error" role="alert">
      <span>{{ error }}</span><button class="ws-link" :disabled="busy" @click="refresh">重新核对</button>
    </div>
    <div v-if="!ready || !course || !graph" class="ws-empty">
      <span v-if="busy" role="status">正在核对课程与图谱…</span>
      <template v-else>
        <h2>{{ error?'请重新选择课程':'先开设一门课' }}</h2>
        <p>开课后即可使用正式知识点准备教学材料、任务和测验。</p>
        <router-link class="ws-link" to="/teacher/courses">前往课程管理</router-link>
      </template>
    </div>
    <div v-else class="work">
      <aside class="inbox" aria-label="草稿收件箱">
        <div class="inbox-head">
          <div class="ws-title"><h2>草稿箱</h2><small>{{ pending }} 份待审阅</small></div>
          <el-input v-model="search" :prefix-icon="Search" clearable placeholder="搜索标题或编号" aria-label="搜索草稿"/>
          <div class="ws-actions tabs" role="group" aria-label="按审阅状态筛选">
            <button v-for="(label,k) in {ALL:'全部',...states}" :key="k" class="ws-tab" :aria-pressed="view===k" @click="view=k">{{ label }}</button>
          </div>
        </div>
        <div class="entries">
          <button v-for="row in visible" class="entry" :key="row.id" :aria-current="head?.id===row.id?'true':undefined" @click="show(row)" :disabled="busy">
            <span class="entry-meta">
              <span><el-icon><component :is="icons[row.kind]"/></el-icon>{{ kinds[row.kind] }}</span>
              <span :class="{ teal:row.state==='APPROVED', amber:row.state==='PENDING' }">{{ states[row.state] }}</span>
            </span>
            <strong>{{ row.title }}</strong>
            <small>{{ room(row.classId) }} · {{ moment(row.changedAt) }}</small>
          </button>
          <p v-if="!visible.length" class="ws-help">{{ rows.length?'筛选范围内暂无记录。':'还没有草稿。可以在网页新建，也可以连接助手。' }}</p>
          <button v-if="hasMore" class="ws-link more" :disabled="busy" @click="more">载入更早的草稿</button>
        </div>
        <div class="box-foot"><el-icon><Link/></el-icon> 本课可见，采用后仍需另行发布。</div>
      </aside>
      <div class="review-pane" v-if="draft">
        <header>
          <button class="back ws-link" @click="active=false"><el-icon><ArrowLeft/></el-icon>草稿箱</button>
          <div class="identity">
            <div class="glyph"><el-icon><component :is="icons[draft.kind]"/></el-icon></div>
            <div>
              <b>{{ kinds[draft.kind] }}　{{ room(draft.classId) }}</b>
              <small v-if="head">#{{ head.id }} · {{ head.origin==='ASSISTANT'?'助手送审':'教师建稿' }} · 第 {{ head.revision }} 版 · 图谱 V{{ draft.graphVersion }}</small>
              <small v-else>本地预览 · 尚未保存到教学服务</small>
            </div>
          </div>
          <span class="state" :class="{done:head?.state==='APPROVED'}">
            {{ dirty?'有未保存修改':head ? states[head.state] : '新稿' }}
          </span>
        </header>
        <div class="review-body" ref="editor" :key="head?.id || 'new-'+draft.kind">
          <input v-if="editable" class="title-edit" type="text" aria-label="草稿标题" v-model="draft.title" maxlength="160" placeholder="填写草稿标题" />
          <h2 v-else>{{ draft.title }}</h2>
          <div v-if="stale" class="ws-warn">
            这份草稿使用图谱 V{{ draft.graphVersion }}，当前为 V{{ graph.graphVersion }}。交接前需重新核对。
            <button class="ws-link" v-if="editable" @click="sync">查看并核对新版</button>
            <router-link class="ws-link" target="_blank" :to="{path:'/teacher/knowledge-graph',query:{courseId:course.id}}">打开图谱</router-link>
          </div>
          <div v-if="draft.kind==='TASK'" class="review-section">
            <div class="ws-grid task-choice">
              <label>任务类型<select v-model="draft.taskType" :disabled="!editable"><option v-for="(name,k) in tasks" :value="k" :key="k">{{ name }}</option></select></label>
              <label>正式知识点 · 至少一个<Topics v-model="draft.knowledgeNodeIds" :nodes="nodes" :disabled="!editable"/></label>
            </div>
            <label>任务说明
              <el-input aria-label="任务说明" v-model="draft.description" type="textarea" :autosize="{minRows:3,maxRows:14}" maxlength="8000" :readonly="!editable" />
            </label>
            <Counterexample v-if="editable && isPython(course.courseName)" @apply="addProblem" />
          </div>
          <PaperReview v-else-if="draft.kind==='PAPER'" v-model="draft" :nodes="nodes" :editable="editable"/>
          <CourseReview v-else-if="draft.kind==='COURSE'" v-model="draft" :graph="graph" :editable="editable" :approved="head?.state==='APPROVED'" @construct="constructGraph"/>
          <div v-else class="review-section">
            <label>下次备课时需要记住什么
              <el-input v-model="draft.description" type="textarea" :rows="5" :readonly="!editable" maxlength="8000"
                        placeholder="例如，下次先用嵌套列表比较浅拷贝。请勿记录个人身份与成绩。" />
            </label>
            <div class="ws-grid">
              <label>有效至当天结束，留空可长期保留
                <input type="date" :disabled="!editable" v-model="draft.expiresOn" aria-label="偏好有效期"/>
              </label>
              <label class="share"><input type="checkbox" v-model="draft.share" :disabled="!editable"/>采用后允许本课程的助手读取</label>
            </div>
            <p class="ws-help">未勾选时仅教师自己能查看。撤销单一连接不影响其他已授权连接，可单独清除偏好。</p>
          </div>
          <label v-if="['COURSE','PAPER'].includes(draft.kind) && (draft.description || editable)">
            {{ draft.kind==='COURSE'?'本期范围与材料取舍':'测验说明' }}
            <el-input v-model="draft.description" type="textarea" :rows="2" maxlength="8000" :readonly="!editable" />
          </label>
          <div v-if="task" class="ws-grid">
            <label>AI 使用规则 · 学习要求可见<el-input v-model="draft.aiPolicy" :readonly="!editable" type="textarea" :rows="3" maxlength="1000"/></label>
            <label>独立检验 · 仅教师<el-input v-model="draft.probe" :readonly="!editable" type="textarea" :rows="3" maxlength="2000"/></label>
          </div>
          <template v-if="task && head && head.referenceId && head.state!=='PENDING'">
            <div v-if="head.state==='APPROVED'" class="ws-inset">
              <div class="ws-title"><b>教学交接 · 知识点引用 #{{ head.referenceId }}</b><span class="teal">未发布</span></div>
              <p>教师包交给任务中心核对。学习要求包仅列知识点、AI 规则和通用独立检验，下载前请检查标题与规则中没有答案。</p>
              <div class="ws-actions">
                <el-button type="primary" :disabled="busy||stale" @click="prepare(false)">预览教师交接包</el-button>
                <el-button :disabled="busy||stale" @click="prepare(true)">预览学习要求</el-button>
              </div>
            </div>
            <Feedback :head="head" :nodes="nodes" :ids="draft.knowledgeNodeIds"
              :can-prepare="!stale && !busy && classes.some(c=>c.id===head?.classId)"
              @retest="mountNew" @received="hasResults=$event"/>
          </template>
          <template v-if="head && item">
            <label v-if="editable">审阅说明
              <el-input v-model="reason" maxlength="500" placeholder="记录取舍或仍需核对的地方，随本次操作保存" />
            </label>
            <details class="ws-details" :open="detail" @toggle="detail=($event.target as HTMLDetailsElement).open">
              <summary>审阅记录 · {{ item.history.length }} 次</summary>
              <div class="history" v-for="record in [...item.history].reverse()" :key="record.revision">
                <b>V{{ record.revision }} {{ verbs[record.action] }}</b>
                <span>{{ moment(record.at) }}</span><span>{{ record.reason }}</span>
                <button v-if="record.action==='APPROVE' && draft.kind!=='MEMO'" class="ws-link" @click="history(record.revision)">回看确认稿</button>
              </div>
            </details>
          </template>
        </div>
        <footer>
          <div class="ws-actions">
            <button class="ws-link" v-if="head && head.state!=='ARCHIVED'" :disabled="busy" @click="save('ARCHIVE')">归档</button>
            <button class="ws-link danger" v-if="head && draft.kind==='MEMO'" :disabled="busy" @click="save('FORGET')">清除偏好</button>
            <span v-if="editable && warning" class="amber">{{ warning }}</span>
            <small v-else-if="hasResults">已有反馈，原版保留。</small>
          </div>
          <div class="ws-actions" v-if="editable">
            <el-button :loading="busy" :disabled="!draft.title.trim() || stale" @click="save('SAVE')">{{ head?'保存修改':'保存到草稿箱' }}</el-button>
            <el-button v-if="head" type="primary" :disabled="busy || !!warning" :icon="Check" @click="save('APPROVE')">确认采用</el-button>
          </div>
          <div class="ws-actions" v-else>
            <el-button :disabled="busy" v-if="!hasResults" @click="save('REOPEN')">重新审阅</el-button>
            <el-button :disabled="busy" v-if="classes.some(c=>c.id===draft?.classId)" @click="variant(draft)">另建变式</el-button>
          </div>
        </footer>
      </div>
      <div v-else class="ws-empty">
        <el-icon size="30"><Document/></el-icon>
        <h2>{{ classes.length?'选择一份待审阅的草稿':'需要开放的教学班' }}</h2>
        <p>在网页写一份任务、按目标核对材料，也可以导入 CLI 生成的本地预览。</p>
        <el-button type="primary" :disabled="busy || !classes.length" @click="newItem">开始备课</el-button>
      </div>
    </div>
    <ConnectionDialog v-if="course" v-model="connect" :course-id="course.id" :course-name="course.courseName"/>
    <el-dialog v-model="newDialog" class="review-modal" title="新建或导入" width="min(580px,94vw)" destroy-on-close>
      <div class="new-content">
        <label>教学班<select v-model="newClass"><option v-for="c in classes" :value="c.id" :key="c.id">{{ c.className }}</option></select></label>
        <div class="kind-grid">
          <button v-for="(label,k) in kinds" :key="k" :aria-pressed="newKind===k" @click="newKind=k">
            <el-icon><component :is="icons[k]"/></el-icon><strong>{{ label }}</strong><small>{{ kindNote[k] }}</small>
          </button>
        </div>
        <label class="upload"><el-icon><Upload/></el-icon> 打开 CLI 预览文件
          <input type="file" accept=".json,application/json" aria-label="导入 CLI 预览" @change="importFile" />
        </label>
        <small>导入沿用预览文件中的班级。先在此设备上查看，按「保存到草稿箱」后才交给教学服务。</small>
        <p v-if="importProblem" role="alert" class="ws-warn">{{ importProblem }}</p>
      </div>
      <template #footer>
        <el-button @click="newDialog=false">取消</el-button>
        <el-button type="primary" :disabled="!newClass" @click="begin">新建{{ kinds[newKind] }}</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="showPacket" class="review-modal" :title="brief?'学习要求预览':'教师交接预览'" width="min(700px,94vw)" destroy-on-close>
      <template v-if="packet">
        <p class="ws-warn">{{ brief?'请确认标题和使用规则没有答案或私人内容。':'教师包可能包含答案与解析，仅供授权的教师和任务中心核对。' }}本次下载不会发布任务。</p>
        <pre>{{ JSON.stringify(packet,null,2) }}</pre>
      </template>
      <template #footer>
        <el-button @click="showPacket=false">关闭</el-button>
        <el-button :loading="busy" type="primary" @click="exportPacket">下载 JSON</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="showOld" title="已采用的历史版本" class="review-modal" width="min(700px,94vw)" destroy-on-close>
      <template v-if="historical">
        <h3>V{{ historical.revision }} · {{ historical.proposal.title }}</h3>
        <p>只读快照。交接时仅接受当前已采用的版本。</p>
        <pre>{{ JSON.stringify(historical.proposal,null,2) }}</pre>
      </template>
      <template #footer>
        <el-button @click="showOld=false">关闭</el-button>
        <el-button v-if="historical && !dirty" type="primary" @click="variant(historical.proposal)">从此版另建变式</el-button>
      </template>
    </el-dialog>
    <GraphImportDialog v-if="course && file" v-model="construct" :course-id="course.id" :reviewed-file="file" @confirmed="constructed" />
  </main>
</template>
