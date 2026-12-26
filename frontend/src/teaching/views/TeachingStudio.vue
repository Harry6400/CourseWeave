<script setup lang="ts">
import { useTeachingContext } from '../navigation/context'
import { computed, inject, defineAsyncComponent, nextTick, ref, watch } from 'vue'
import { routeLocationKey } from 'vue-router'
import FindButton from '../navigation/FindButton.vue'
import PageContext from '../components/PageContext.vue'
import {
  Collection,
  FolderOpened,
  CircleCheck,
  EditPen,
  DataAnalysis,
  Headset,
  Notebook,
  DocumentChecked,
  TrendCharts,
} from '@element-plus/icons-vue'
import { COURSE_NAME } from '../course'
import { useTeachingStudio } from '../studio/useTeachingStudio'
import DigitalTutor from '../studio/DigitalTutor.vue'
import LessonDesigner from '../studio/LessonDesigner.vue'
import ClassroomReview from '../studio/ClassroomReview.vue'
import NotebookComparison from '../studio/review/NotebookComparison.vue'
import { linkedLessons } from '../studio/linkedLessons'
import SourceReview from '../studio/SourceReview.vue'
import LessonReturn from '../components/LessonReturn.vue'

const EvidenceSummary = defineAsyncComponent(() => import('../studio/review/EvidenceSummary.vue'))
const InspectionPanel = defineAsyncComponent(() => import('../studio/inspection/InspectionPanel.vue'))
const ResearchPanel = defineAsyncComponent(() => import('../studio/research/ResearchPanel.vue'))
const LessonLibrary = defineAsyncComponent(() => import('../studio/library/LessonLibrary.vue'))
const tutorTopic = ref('')
function rehearse(topic: string) {
  tutorTopic.value = topic
  pane.value = 'tutor'
}
const restoreFile = ref<HTMLInputElement>()
const classroom = ref<InstanceType<typeof ClassroomReview>>()
const pendingObservation = computed(() => classroom.value?.pendingObservation === true)
const {
  course,
  classId,
  classes,
  roster,
  nodes,
  edges,
  files,
  versions,
  version,
  revision,
  book,
  busy,
  ready,
  error,
  epoch,
  mode,
  preference,
  memoryOpen,
  stored,
  expires,
  api,
  dirty,
  saved,
  load,
  save,
  saveClassroom,
  remember,
  handoff,
  backup,
  restore,
  refreshGraph,
  refreshSources,
  pane,
  startInEvidence,
  linkedPanel,
  evidenceTarget,
  switchClass,
  libraryOpen,
  libraryTab,
  openLibrary,
  previous,
  history,
  useSelection,
  undoSelection,
  capture,
} = useTeachingStudio(() => pendingObservation.value)
const studioRoute = inject(routeLocationKey, undefined)
const studioTools: Record<string, string> = {
  design: 'design', walk: 'design', tutor: 'tutor', inspect: 'inspect', research: 'research',
  updates: 'sources', observe: 'classroom', evidence: 'classroom', retests: 'classroom',
}
const classroomTools = { prediction: '预测与进度', feedback: '分层反馈', errors: '错因分组', peers: '同伴编程' } as const
const purpose: Record<string, string> = {
  design: '选知识点，写学习目标与任务要求。需要试讲时可先预演。',
  classroom: '从预测、课堂观察到复测，记录学生如何解决问题。',
  tutor: '准备代码与讲稿，核稿后逐步演示。',
  sources: '整理自学材料，记录课程更新。',
  inspect: '课前检查数据表或讲稿，定位需要修正的内容。',
  research: '回看课堂证据，整理下一轮教学改进。',
}
const designer = ref<InstanceType<typeof LessonDesigner>>()
async function jump(id: string) {
  if (!ready.value) return
  if (id === 'library') return openLibrary()
  if (id === 'preferences') { memoryOpen.value = true; return }
  if (Object.hasOwn(classroomTools, id)) {
    pane.value = 'classroom'
    await nextTick()
    classroom.value?.selectPanel(classroomTools[id as keyof typeof classroomTools])
    return
  }
  if (!Object.hasOwn(studioTools, id)) return
  pane.value = studioTools[id]
  await nextTick()
  if (id === 'walk') designer.value?.walkthrough?.reveal()
  if (id === 'observe') classroom.value?.resumeObservation()
  if (id === 'evidence') classroom.value?.openSummary()
  if (id === 'retests') classroom.value?.showRetests()
}
const initialTool = studioRoute?.query.tool
if (typeof initialTool === 'string') {
  watch(ready, value => { if (value) void jump(initialTool) }, { once: true, flush: 'post' })
}
async function resumeObservation() {
  pane.value = 'classroom'
  await nextTick()
  classroom.value?.resumeObservation()
}
const related = computed(() => linkedLessons(book.value, nodes.value, evidenceTarget.value))
async function openRetests() {
  pane.value = 'classroom'
  await nextTick()
  classroom.value?.showRetests()
}
const currentPoint = computed(() => {
  const draft = book.value.draft
  if (
    draft.graphVersion === version.value &&
    draft.knowledgeNodeIds.length === 1 &&
    nodes.value.some((n) => n.id === draft.knowledgeNodeIds[0])
  )
    return draft.knowledgeNodeIds[0]
  return undefined
})
function applySelection(selection: Parameters<typeof useSelection>[0]) {
  useSelection(selection)
  pane.value = 'design'
}
const rehearsal = inject('teachingRehearsal', false)
useTeachingContext(() => ready.value && course.value
  ? { courseId: course.value.id, classId: classId.value || undefined, python: true } : undefined)
</script>
<template>
  <div class="studio" v-loading="busy">
    <header class="studio-head">
      <PageContext title="教学设计" :note="purpose[pane] || COURSE_NAME" />
      <FindButton :course-id="course?.id" :class-id="classId || undefined" @local="jump" />
      <div v-if="ready || classes.length" class="tools">
        <LessonReturn v-if="ready && !busy && course && classId" :course-id="course.id" :class-id="classId" :version="version" />
        <el-select popper-class="teaching-options" :show-arrow="false"
          aria-label="教学班"
          :model-value="classId"
          style="width: min(235px, 100%)"
          @change="switchClass"
          placeholder="选择开放的教学班"
        >
          <el-option v-for="c in classes" :key="c.id" :label="c.className + ' · #' + c.id" :value="c.id" />
        </el-select>
        <span class="save-state" aria-live="polite" :class="{ unsaved: ready && (dirty || pendingObservation) }">{{
          !ready ? '按教学班独立备课' : dirty ? '尚未保存' : pendingObservation ? '观察尚未登记'
            : rehearsal ? '仅本页 · 刷新重置' : '已同步'
        }}</span>
        <NotebookComparison v-if="ready && classId && !rehearsal" :key="classId" :api="api"
          :version="version" :revision="revision" :saved="saved" :current="book" :busy="busy"
          @reload="load(classId)" @backup="backup" />
        <div class="studio-actions">
          <el-button :disabled="!ready" :icon="Collection" @click="openLibrary()">教案库</el-button>
          <el-dropdown trigger="click" :disabled="!ready">
            <el-button :disabled="!ready" :icon="FolderOpened">偏好与备份</el-button>
            <template #dropdown
              ><el-dropdown-menu>
                <el-dropdown-item @click="memoryOpen = true">教学偏好</el-dropdown-item>
                <el-dropdown-item @click="backup">导出本班备份</el-dropdown-item>
                <el-dropdown-item @click="restoreFile?.click()">从本班备份恢复</el-dropdown-item>
              </el-dropdown-menu></template
            >
          </el-dropdown>
          <input type="file" accept=".json" hidden ref="restoreFile" @change="restore" />
          <el-button :disabled="!ready" class="save-book" :icon="CircleCheck" type="primary" @click="save"
            >保存本班记录</el-button
          >
        </div>
      </div>
    </header>
    <div v-if="pendingObservation" class="note" role="status">
      课堂观察尚未登记。填写完成后请点「记录本次证据」或「保存更正」。
      <el-button link type="primary" @click="resumeObservation">返回表单</el-button>
    </div>
    <el-alert v-if="error" :closable="false" type="warning" :title="error">
      <el-button v-if="ready" link :disabled="busy" @click="refreshSources">刷新资料和图谱，保留修改</el-button>
      <el-button v-if="ready" link @click="backup">备份本地编辑</el-button>
      <el-button v-if="classId || !classes.length" link @click="load(classId)">重新载入</el-button>
    </el-alert>
    <el-empty v-if="!busy && !ready && !error" description="请先开设 Python 课程并准备一个开放的教学班">
      <RouterLink v-if="course" :to="'/teacher/courses/' + course.id + '/classes'">管理教学班</RouterLink>
      <RouterLink v-else to="/teacher/courses?action=create">开设课程</RouterLink>
    </el-empty>
    <LessonLibrary
      v-if="ready && classId && course && libraryOpen"
      :key="classId"
      :api="history"
      :initial-tab="libraryTab"
      :room="(classes.find((c) => c.id === classId)?.className || '教学班') + ' · #' + classId"
      :book="book"
      :version="version"
      :revision="revision"
      :nodes="nodes"
      :files="files"
      @close="libraryOpen = false"
      @apply="applySelection"
    />
    <el-tabs :key="epoch" v-if="ready && classId && course" v-model="pane" class="studio-tabs">
      <p class="purpose" v-if="pane === 'design'">仅保存本班备课记录，不会发布给学生。</p>
      <el-tab-pane label="任务设计" name="design">
        <template #label
          ><el-icon><EditPen /></el-icon>任务设计</template
        >
        <section v-if="linkedPanel === 'design'" class="note" aria-label="关联教学设计">
          <p v-if="evidenceTarget?.problem" role="status">{{ evidenceTarget.problem }}</p>
          <template v-else>
            <b>{{ related.topic }} · 本班关联设计 {{ related.matches.length }} 份</b>
            <p v-if="!related.matches.length">未找到当前版本的关联设计。可在下方任务设计中选择这个知识点。</p>
            <details v-for="(lesson, i) in related.matches" :key="i" :open="related.matches.length === 1">
              <summary>{{ lesson === book.draft ? '当前草稿' : '存档' }} · {{ lesson.title || '未命名设计' }}</summary>
              <p>{{ lesson.goal || '尚未填写教学目标' }}</p>
              <p>{{ lesson.statement }}</p>
              <p v-if="lesson.probes">课堂追问　{{ lesson.probes }}</p>
            </details>
            <small>展开只查看内容。下方编辑器保留当前草稿。</small>
            <el-button link type="primary" @click="openLibrary('lessons')">从教案库选用</el-button>
          </template>
        </section>
        <nav class="design-context" aria-label="本班备课资料">
          <RouterLink
            :to="{
              path: '/teacher/knowledge-graph',
              query: { classId, nodeId: currentPoint, insights: '1' },
            }"
            >知识图谱 V{{ version }} · {{ nodes.length }} 个已确认知识点</RouterLink
          >
          <RouterLink
            :to="{
              path: '/teacher/resources',
              query: { courseId: course.id, classId, nodeId: currentPoint, v: version },
            }"
            >本班可见资料 · {{ files.length }} 份</RouterLink
          >
          <el-button type="primary" link @click="capture('KEEP')">留存版本</el-button>
          <el-button v-if="book.designs.length" link @click="openLibrary('lessons')"
            >本班课次 · {{ book.designs.length }}</el-button
          >
          <span v-if="!nodes.length">请先在图谱中确认知识点，再关联任务。</span>
        </nav>
        <div v-if="previous" class="note" role="status">
          已切换至「{{ book.draft.title }}」。保存前可恢复切换前的草稿。
          <el-button link type="primary" @click="undoSelection">撤销切换</el-button>
        </div>
        <div v-if="book.research.memos.some((m) => !m.done)" class="note">
          下节课提醒　{{ book.research.memos.find((m) => !m.done)?.next }}
          <el-button link @click="pane = 'research'">查看复盘</el-button>
        </div>
        <LessonDesigner
          ref="designer"
          :key="classId"
          :book="book"
          :edges="edges"
          v-model="book.draft"
          :nodes="nodes"
          :files="files"
          :versions="versions"
          @refresh-sources="refreshSources"
          :version="version"
          :api="api"
          :memory="stored"
          :revision="revision"
          @lecture="rehearse"
          @retests="openRetests"
          @archive="capture('NEXT')"
          @handoff="handoff"
        />
      </el-tab-pane>
      <el-tab-pane label="课堂与学情" name="classroom" lazy>
        <template #label
          ><el-icon><DataAnalysis /></el-icon>课堂与学情</template
        >
        <ClassroomReview
          ref="classroom"
          :key="classId"
          v-model="book"
          :nodes="nodes"
          :count="roster[classId] || 0"
          :start-in-evidence="startInEvidence"
          :start-in-retests="linkedPanel === 'retests'"
          :start-in-observations="linkedPanel === 'observations'"
          :evidence-target="evidenceTarget"
          @save="saveClassroom"
        >
          <template #summary="{ task }">
            <EvidenceSummary
              :book="book"
              :task="task"
              :nodes="nodes"
              :api="api"
              :version="version"
              :revision="revision"
              :dirty="dirty"
              :busy="busy"
              :class-id="classId"
              :course-id="course.id"
              :preferred-node-id="evidenceTarget?.id"
              @design="pane = 'design'"
            />
          </template>
        </ClassroomReview>
      </el-tab-pane>
      <el-tab-pane label="数字助教试讲" name="tutor" lazy>
        <template #label
          ><el-icon><Headset /></el-icon>数字助教试讲</template
        >
        <section class="sheet">
          <h2>代码讲稿与预测停顿</h2>
          <DigitalTutor
            v-if="pane === 'tutor'"
            :initial-topic="tutorTopic"
            :nodes="nodes"
            :selected="book.draft.graphVersion === version ? book.draft.knowledgeNodeIds : []"
            v-model="book.narration"
            @save="save"
          />
        </section>
      </el-tab-pane>
      <el-tab-pane label="自学与课程更新" name="sources" lazy>
        <template #label
          ><el-icon><Notebook /></el-icon>自学与课程更新</template
        >
        <SourceReview :key="classId" :api="api" v-model="book" :nodes="nodes" :files="files" @save="save" />
      </el-tab-pane>
      <el-tab-pane label="材料预检" name="inspect" lazy>
        <template #label
          ><el-icon><DocumentChecked /></el-icon>材料预检</template
        >
        <InspectionPanel :key="classId" :course-id="course.id" :class-id="classId" />
      </el-tab-pane>
      <el-tab-pane label="教研复盘" name="research" lazy>
        <template #label
          ><el-icon><TrendCharts /></el-icon>教研复盘</template
        >
        <ResearchPanel
          :key="classId"
          v-model="book.research"
          :nodes="nodes"
          :planned="book.draft.knowledgeNodeIds"
          :course-id="course.id"
          :api="api"
          @save="save"
          @refresh="refreshGraph"
        />
      </el-tab-pane>
    </el-tabs>
    <el-dialog v-model="memoryOpen" title="本班教学偏好" class="studio-preferences" width="min(520px,94vw)"
      :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
      <div class="preference-fields">
        <p>每次生成教案前可选择是否带入偏好。只保存你确认的教学方式，不保存对话。请勿填写个人信息。</p>
        <div>
          <b>保留时长</b>
          <el-radio-group v-model="mode" aria-label="偏好保留时长" :disabled="busy">
            <el-radio value="OFF">不记忆</el-radio>
            <el-radio value="SHORT">1 小时</el-radio>
            <el-radio value="LONG">长期</el-radio>
          </el-radio-group>
        </div>
        <div v-if="mode !== 'OFF'">
          <b>教学方式</b>
          <el-input v-model="preference" aria-label="教学方式" type="textarea" :rows="3" maxlength="200"
            :disabled="busy" show-word-limit placeholder="例如，先给反例，再让学生解释数据行如何匹配。" />
          <p v-if="!preference.trim()" role="status">填写教学方式后即可保存。</p>
        </div>
        <p v-else class="memory-note" role="status">
          {{ stored ? '确认更新时将询问是否删除已保存的偏好。' : '当前未保存偏好。选择「1 小时」或「长期」后可以填写教学方式。' }}
        </p>
        <p v-if="expires">原记录到期时间 {{ new Date(expires).toLocaleString() }}</p>
        <p v-if="error" role="alert">{{ error }}</p>
      </div>
      <template #footer>
        <div class="preference-actions">
          <el-button v-if="stored && mode !== 'OFF'" type="danger" text :disabled="busy" @click="remember(true)">删除偏好</el-button>
          <div>
            <el-button :disabled="busy" @click="memoryOpen = false">取消</el-button>
            <el-button type="primary" :loading="busy" :disabled="mode !== 'OFF' && !preference.trim()" @click="remember()">
              {{ mode === 'OFF' && !stored ? '完成' : '确认更新' }}
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>
<style>
/* The dialog can render outside the studio tab. Keep its action groups together. */
.studio-preferences.el-dialog { padding: clamp(18px, 3vw, 24px); }
.studio-preferences .el-dialog__header { padding: 0 32px 14px 0; }
.studio-preferences .preference-fields { display: grid; gap: 18px; color: var(--ink); }
.studio-preferences .preference-fields b { display: block; margin-bottom: 8px; font-size: 14px; }
.studio-preferences .preference-fields p { margin: 0; font-size: 14px; line-height: 1.7; color: var(--muted); }
.studio-preferences .preference-fields [role=alert] { color: #ad3037; }
.studio-preferences .preference-fields .memory-note { padding: 11px 14px; border-radius: 9px; background: var(--wash); }
.studio-preferences .preference-fields .el-radio-group { gap: 8px 24px; }
.studio-preferences .preference-fields .el-radio { margin: 0; }
.studio-preferences .el-textarea + p { margin-top: 6px; font-size: 13px; }
.studio-preferences .el-dialog__footer { padding-top: 22px; }
.studio-preferences .preference-actions, .studio-preferences .preference-actions > div {
  display: flex; align-items: center; flex-wrap: wrap; gap: 12px;
}
.studio-preferences .preference-actions > div { margin-left: auto; }
.studio-preferences .preference-actions .el-button { min-height: 38px; margin: 0; }
.studio-preferences .preference-actions .el-button--danger { color: #b5313e; padding-inline: 6px; }
@media (max-width: 400px) {
  .studio-preferences .preference-actions > div { width: 100%; }
  .studio-preferences .preference-actions > div .el-button { flex: 1; }
}
.studio-private.el-overlay {
  background: #fff;
}
.studio {
  container-type: inline-size;

  padding: var(--page-pad);
  color: var(--ink);
}
.studio .studio-head,
.studio .tools {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.studio .studio-head {
  justify-content: space-between;
  margin-bottom: 12px;
}
.studio .studio-head > .tools {
  flex: 1 1 auto;
  max-width: 100%;
  gap: 8px;
}
.studio .studio-actions { display: flex; gap: 8px; align-items: center; }
.studio .studio-head .check-icon { display: none; }
.studio .tools .save-state { color: var(--muted); font-size: 13px; margin-right: auto; }
.studio .tools .save-state.unsaved { color: #945114; }
.studio p.purpose { font-size: 13px; margin: 0 0 8px; }
.studio .unsaved {
  color: #945114;
  font-weight: 600;
}
.studio .design-context {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 20px;
  margin: 0 0 12px;
  font-size: 14px;
}
.studio .design-context a {
  text-decoration: none;
  border-bottom: 1px solid #b8ccf5;
  padding: 4px 0;
}
.studio .design-context a:hover {
  border-color: currentColor;
}
.studio .design-context span {
  color: #805012;
}

.studio .tools > * {
  max-width: 100%;
}
.studio .studio-tabs .el-form-item__content {
  min-width: 0;
}
@media (max-width: 650px) {
  .studio .studio-head > .tools {
    gap: 8px;
  }
  .studio .studio-head > .tools .el-select {
    flex-basis: 100%;
  }
  .studio .studio-head > .tools .el-button {
    padding-inline: 10px;
  }
  .studio .studio-tabs .sheet {
    padding: 10px;
  }
  .studio .tools .el-radio-group {
    max-width: 100%;
  }
}
.studio h2 {
  font-size: 17px;
  margin: 0 0 16px;
}
.studio h3 {
  font-size: 15px;
  margin: 16px 0 10px;
}
.studio p,
.studio small,
.studio li {
  color: var(--muted);
  line-height: 1.7;
  font-size: 13px;
  margin: 6px 0;
}
.studio .sheet {
  background: #fff;
  border-radius: 12px;
  border: 1px solid var(--line);
  padding: 18px 22px;
}
.studio .studio-tabs {
  padding: 0;
  min-width: 0;
}
.studio .studio-tabs > .el-tabs__header {
  background: white;
  padding: 4px;
  border: 1px solid #dce7fc;
  border-radius: 10px;
  margin-bottom: 10px;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__nav-wrap {
  padding: 0;
  margin: 0;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__nav-wrap:after,
.studio .studio-tabs > .el-tabs__header :is(.el-tabs__nav-prev, .el-tabs__nav-next, .el-tabs__active-bar) {
  display: none;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__nav {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  width: 100%;
  transform: none !important;
  gap: 4px;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__item {
  height: 34px;
  gap: 5px;
  color: #394968;
  font-size: 13px;
  padding: 0;
  min-width: 0;
  border-radius: 8px;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__item .el-icon {
  font-size: 17px;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__item:hover {
  background: var(--wash);
}
.studio .studio-tabs > .el-tabs__header .el-tabs__item.is-active {
  background: #dce7fc;
  color: var(--blue-dark);
  font-weight: 650;
}
.studio .studio-tabs > .el-tabs__header .el-tabs__item:focus-visible {
  outline: 2px solid var(--blue);
  outline-offset: -2px;
}
.studio .studio-head .el-button {
  padding: 0 10px;
  margin-left: 0;
  font-size: 13px;
  height: 32px;
  border-radius: 8px;
}
.studio .studio-head .el-select__wrapper {
  min-height: 32px;
  font-size: 13px;
  padding-block: 4px;
  border-radius: 8px;
}
.studio .studio-head .el-button .el-icon {
  font-size: 16px;
}
.studio .studio-head .save-book {
  font-weight: 600;
}
.studio .sheet {
  min-width: 0;
  margin-bottom: 16px;
  overflow-wrap: anywhere;
}
.studio .split {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr);
  gap: 18px;
  margin-top: 12px;
}
.studio .pair {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.studio .note {
  padding: 12px 16px;
  margin: 12px 0;
  background: var(--soft);
  color: var(--blue);
  border-radius: 8px;
  line-height: 1.65;
  font-size: 14px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.studio .warning {
  background: #fff6e5;
  color: #804600;
}
.studio .el-form-item {
  margin-bottom: 14px;
}
.studio .line {
  padding: 12px 0;
  border-bottom: 1px solid var(--line);
  line-height: 1.65;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.studio .el-dialog__footer { display: flex; align-items: center; justify-content: flex-end; gap: 12px; }
.studio .preference-actions { width: 100%; }
.studio .el-button + .el-button {
  margin-left: 0;
}
.studio .el-date-editor.el-input {
  width: 100%;
}
.studio .tools .el-button--primary {
  background: var(--blue);
  border-color: var(--blue);
}
.studio .tools .el-button--primary:disabled {
  opacity: 0.55;
}
.studio a {
  color: var(--blue);
}
@media (max-width: 1120px) {
  .studio .split {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 650px) {
  .studio .pair {
    grid-template-columns: 1fr;
  }
  .studio .sheet {
    padding: 12px;
  }
}
@container (max-width:775px) {
  .studio .studio-tabs > .el-tabs__header .el-tabs__nav {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .studio .studio-head > .tools > .el-select { flex: 1; min-width: 165px; }
  .studio .studio-head > .tools .el-button { padding-inline: 7px; }
  .studio .split {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
}
@container (max-width:650px) {
  .studio .studio-head > .tools > .el-select { flex: 1 1 0; min-width: 0; }
  .studio .studio-actions { width: 100%; }
  .studio .studio-actions > :is(.el-button,.el-dropdown) { flex: 1 1 auto; }
  .studio .studio-actions .el-dropdown .el-button { width: 100%; }
}
@container (max-width:460px) {
  .studio .studio-tabs > .el-tabs__header .el-tabs__nav {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .studio .studio-tabs > .el-tabs__header .el-tabs__item {
    font-size: 13px;
    gap: 4px;
  }
  .studio .pair {
    grid-template-columns: minmax(0, 1fr);
  }
  .studio .tools .save-state { font-size: 12px; }
  .studio .studio-head .el-button .el-icon {
    display: none;
  }
  .studio .studio-head .el-button .el-icon + span {
    margin-left: 0;
  }
  .studio .studio-head > .tools .el-button {
    font-size: 12px;
  }
  .studio .studio-head .el-button .check-icon { display: inline-flex; }
  .studio .studio-head .check-label { display: none; }
  .studio .studio-head [aria-label="核对保存版本"] { min-width: 36px; }
}
.studio .purpose span { display: inline-block; color: var(--muted); }
.studio [aria-label="本班保存版本"] { margin: 0; color: var(--muted); }
.studio [aria-label="本班保存版本"]:has(.note, [role="alert"]) { order: 1; width: 100%; }
@media (pointer: coarse) {
  .studio .studio-head :is(.el-button,.el-select__wrapper),
  .studio .studio-tabs > .el-tabs__header .el-tabs__item { min-height: 40px; }
}
.studio [aria-label="本班保存版本"] > .el-button { color: var(--blue); font-size: 13px; }
.studio .studio-tabs > .el-tabs__header .el-tabs__item { transition: color .13s, background-color .15s; }
.studio .studio-tabs .el-tab-pane:not([style*="display: none"]) { animation: lesson-pane .16s ease-out; }
@keyframes lesson-pane { from { opacity: .65; transform: translateY(2px); } }
</style>
