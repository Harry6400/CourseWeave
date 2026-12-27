<script setup lang="ts">
import TeachingSelect from '../components/TeachingSelect.vue'
import { isPython } from '../course'
import { useTeachingContext } from '../navigation/context'
import { computed, inject, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import FindButton from '../navigation/FindButton.vue'
import PageContext from '../components/PageContext.vue'
import { Document, Right, Upload, Collection, User, ArrowDown, ArrowUp } from '@element-plus/icons-vue'
import { classCourseName, getAllClasses, type TeachingClass } from '../api/classes'
import type { KnowledgeNodeRecord } from '../api/knowledge'
import { getResourcePreview, reuseResource, type CourseResource } from '../api/resources'
import { linkedIds, reusableFiles } from '../materialCoverage'
import { compareMaterials, loadPlanning } from '../planning'
import type { EditionSummary } from '../api/editions'
import { publishTeachingChange, useTeachingChanges } from '../flow/changes'
import { isDraft } from '../flow/materialScope'

const route = useRoute()
const router = useRouter()
const toast = inject<(text: string) => void>('showTeacherToast')
const roster = ref<TeachingClass[]>([])
const courses = computed(() => roster.value.filter(c => c.id === c.courseId))
const course = computed(() => route.query.courseId !== undefined
  ? courses.value.find(c => c.id === Number(route.query.courseId)) : courses.value[0])
const classes = computed(() => roster.value.filter(c => c.courseId === course.value?.id))
const graph = ref<KnowledgeNodeRecord[]>([])
const files = ref<CourseResource[]>([])
const versions = ref<EditionSummary[]>([])
const versionMap = computed(() => new Map(versions.value.map(item => [item.id, item])))
const loading = ref(true)
const error = ref(false)
const saving = ref(false)
const confirmation = ref<CourseResource>()
const gapsOnly = computed({
  get: () => route.query.gaps === '1',
  set: value => {
    const next = value && position.value < 0 ? issues.value[0] : undefined
    const query = next ? { ...route.query, catalogNodeId: next.chapterId, classId: next.classId, nodeId: undefined }
      : route.query
    void router.replace({ query: { ...query, gaps: value ? '1' : undefined } })
  },
})
const matrix = computed(() => course.value && !loading.value && !error.value ? compareMaterials(course.value, classes.value, graph.value, files.value, versions.value) : [])
function cellLabel(group: ReturnType<typeof compareMaterials>[number]['cells'][number]) {
  if (group.archived) return '已归档'
  if (!group.rows.length) return '未关联知识点'
  if (group.unknown) return '待核对'
  if (!group.missing.length) return '齐全'
  return group.missing.length === 1 ? '待补「' + group.missing[0]?.nodeName + '」' : '缺 ' + group.missing.length + ' 项'
}
const issues = computed(() => matrix.value.flatMap(row =>
  row.cells.filter(group => !group.archived && group.rows.length && (group.unknown || group.missing.length))
    .map(group => ({ chapterId: row.id, classId: group.id }))))
const pending = computed(() => new Set(issues.value.map(item => item.chapterId)))
const rows = computed(() => matrix.value.filter(row => !gapsOnly.value || pending.value.has(row.id)))
const needsCheck = computed(() => matrix.value.some(r => r.cells.some(c => !c.archived && c.unknown)))
const hasPoints = computed(() => matrix.value.some(r => r.cells.some(c => !c.archived && c.rows.length)))
const position = computed(() => issues.value.findIndex(item =>
  item.chapterId === chapter.value?.id && item.classId === target.value?.id))
function nextGap() {
  const next = issues.value[(position.value + 1) % issues.value.length]
  if (next) void choose(next.chapterId, next.classId)
}
const chapter = computed(() => route.query.catalogNodeId !== undefined
  ? rows.value.find(c => c.id === Number(route.query.catalogNodeId))
  : rows.value.find(r => pending.value.has(r.id)) ?? rows.value[0])
const target = computed(() => route.query.classId !== undefined ? classes.value.find(c => c.id === Number(route.query.classId))
  : classes.value.find(c => c.status === 'OPEN' && chapter.value?.cells.some(cell => cell.id === c.id && cell.missing.length))
    ?? classes.value[0])
const cell = computed(() => chapter.value?.cells.find(c => c.id === target.value?.id))
const selected = computed(() => route.query.nodeId !== undefined
  ? cell.value?.rows.find(r => r.point.id === Number(route.query.nodeId))
  : cell.value?.rows.find(r => !r.files.length) ?? cell.value?.rows[0])
const compactTopics = computed(() => (cell.value?.rows.length ?? 0) > 4)
const candidates = computed(() => selected.value && target.value?.status === 'OPEN' && !cell.value?.unknown && !selected.value.files.length
  ? reusableFiles(files.value, target.value.id, selected.value.point.id, versions.value) : [])
// For published editions, use the source's audience editor instead of copying its file.
const otherEditions = computed(() => {
  const row = selected.value
  if (!row || row.files.length || cell.value?.unknown || target.value?.status !== 'OPEN') return []
  return files.value.filter(f => versionMap.value.has(f.id) && !isDraft(versionMap.value.get(f.id))
    && linkedIds(f.knowledgeNodeIdsJson)?.includes(row.point.id))
})
// Show one actual excerpt without preloading every file in a large course.
const excerpt = ref('')
watch(() => candidates.value[0], async (file, _, onCleanup) => {
  excerpt.value = ''
  if (!file || !/\.(docx|pptx)$/i.test(file.fileName)) return
  let active = true
  onCleanup(() => { active = false })
  try {
    const { data } = await getResourcePreview(file.id)
    const lines = data.paragraphs ?? data.slides?.[0]?.lines ?? []
    if (active && data.resourceId === file.id) excerpt.value = lines.slice(0, 3).join(' ').slice(0, 120)
  } catch { /* Optional excerpt. The full preview handles unavailable files. */ }
})
const catalogLink = computed(() => ({ path: '/teacher/courses/' + course.value?.id + '/catalog',
  query: { catalogNodeId: chapter.value?.id, classId: target.value?.id } }))
const nameOf = (id: number) => classes.value.find(c => c.id === id)?.className
const preview = (id: number, classId?: number) => ({ name: 'teacher-resources',
  query: { courseId: course.value?.id, resourceId: id, classId, preview: '1' } })
const detail = ref<HTMLElement>()
const grid = ref<HTMLElement>()
function backToGrid() {
  const button = grid.value?.querySelector<HTMLButtonElement>('td [aria-pressed=true]')
  button?.focus({ preventScroll: true })
  button?.scrollIntoView({ block: 'center', inline: 'nearest' })
}
function showDetail() {
  const panel = detail.value
  const table = panel?.previousElementSibling as HTMLElement | null
  if (panel && table && panel.offsetTop > table.offsetTop) {
    panel.focus({ preventScroll: true })
    panel.scrollIntoView({ block: 'start' })
  } else {
    grid.value?.querySelector('td [aria-pressed=true]')?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  }
}
async function choose(id: number, classId: number, nodeId?: number) {
  if (saving.value) return
  await router.replace({ query: { courseId: course.value?.id, catalogNodeId: id, classId, nodeId, gaps: route.query.gaps } })
  await nextTick()
  if (!nodeId) showDetail()
}

let request = 0
async function load() {
  const seq = ++request
  loading.value = true
  error.value = false
  confirmation.value = undefined
  try {
    const all = await getAllClasses()
    if (seq !== request) return
    roster.value = all
    const id = course.value?.id
    if (!id) return
    const snapshot = await loadPlanning(id, all)
    if (seq !== request) return
    graph.value = snapshot.graph
    files.value = snapshot.files
    versions.value = snapshot.versions
  } catch {
    if (seq === request) error.value = true
  } finally {
    if (seq === request) {
      loading.value = false
      if (seq === 1 && route.query.nodeId && selected.value) {
        await nextTick()
        showDetail()
      }
    }
  }
}
watch(() => route.query.courseId, (id, previous) => {
  // Choosing a cell adds the default course to the URL, without changing the data.
  if (!loading.value && !error.value && !previous && Number(id) === courses.value[0]?.id) return
  void load()
}, { immediate: true })
watch(() => route.fullPath, () => { confirmation.value = undefined })

useTeachingChanges(changes => {
  if (!saving.value && (changes.has('graph') || changes.has('classes') || changes.has('materials'))) void load()
})

async function copy() {
  const file = confirmation.value
  const cls = target.value
  const point = selected.value?.point
  if (!file || !cls || !point || saving.value || cls.status !== 'OPEN' || !candidates.value.includes(file)) return
  const seq = request
  saving.value = true
  try {
    const chapterId = chapter.value?.id
    const { data } = await reuseResource(file, cls.id, point.id)
    publishTeachingChange('materials')
    if (seq !== request) return
    if (data.classId !== cls.id) throw new Error()
    const sameCell = cls.id === target.value?.id && chapterId === chapter.value?.id
    files.value = [data, ...files.value]
    if (!sameCell) return
    // If this was the last gap in a filtered row, show the refreshed result before moving on.
    await router.replace({ query: { ...route.query, courseId: course.value?.id, classId: cls.id,
      gaps: chapterId && pending.value.has(chapterId) ? route.query.gaps : undefined,
      catalogNodeId: chapterId, nodeId: point.id } })
    toast?.('已加入' + cls.className + ' · ' + point.nodeName)
  } catch {
    if (seq !== request) return
    await load()
    toast?.('请核对最新的来源资料和目标班级，再尝试复用')
  } finally {
    saving.value = false
    confirmation.value = undefined
  }
}
useTeachingContext(() => course.value && !loading.value && !error.value ? {
  courseId: course.value.id, python: isPython(classCourseName(course.value)),
  classId: target.value?.status === 'OPEN' ? target.value.id : undefined, catalogNodeId: chapter.value?.id,
} : undefined)
</script>

<template>
  <div class="compare" v-loading="loading">
    <header>
      <div>
        <div class="title-line"><PageContext title="班级对照" note="按章节核对各班资料，定位缺口" />
          <FindButton :ordinary="!!course && !isPython(classCourseName(course))" :course-id="course?.id" :class-id="target?.status === 'OPEN' ? target.id : undefined" />
        </div>
        <TeachingSelect v-if="courses.length" label="切换课程" :model-value="course?.id" :disabled="saving"
          placeholder="请选择课程" :options="courses.map(c => ({ value: c.id, label: classCourseName(c) }))"
          @change="router.replace({ query: { courseId: $event } })" />
      </div>
      <div class="actions" v-if="course">
        <el-button :icon="User" @click="router.push('/teacher/courses/' + course.id + '/classes')">管理教学班</el-button>
        <el-button type="primary" :icon="Collection" @click="router.push(catalogLink)">课程目录</el-button>
      </div>
    </header>
    <el-result v-if="error" icon="warning" title="未能加载班级资料">
      <template #extra><el-button @click="load">重新加载</el-button></template>
    </el-result>
    <template v-else-if="!loading">
      <el-empty v-if="!course || !matrix.length" :description="!course ? '请先选择可用课程' : '先在课程目录中添加章节，再核对资料'">
        <RouterLink :to="course ? catalogLink : '/teacher/courses'">{{ course ? '编辑目录' : '课程管理' }}</RouterLink>
      </el-empty>
      <div v-else class="spread">
        <section>
          <div class="toolbar">
            <div>
              <h2>章节资料</h2>
              <small role="status">{{ classes.length }} 个班 · {{ matrix.length }} 个章节中，{{ !hasPoints ? '开放班暂无关联知识点' : pending.size ? pending.size + ' 个' + (needsCheck ? '待核对' : '缺资料') : '已关联的知识点均有资料' }}</small>
            </div>
            <div class="segment">
              <button :disabled="saving" :aria-pressed="!gapsOnly" @click="gapsOnly = false">全部章节</button>
              <button :disabled="saving" :aria-pressed="gapsOnly" @click="gapsOnly = true">{{ needsCheck ? '只看待核对' : '只看缺口' }}</button>
            </div>
          </div>
          <p v-if="!chapter && rows.length" class="stale" role="status">原章节已变更或不在当前筛选中，请重新选择。</p>
          <div ref="grid" class="scroller" v-if="rows.length" tabindex="0" aria-label="按班级和章节横向滚动">
            <table aria-label="各班章节资料对照">
              <thead><tr><th scope="col">授课内容</th>
                <th v-for="c in classes" :key="c.id" scope="col" :class="{ pinned: c.id === target?.id }">
                  {{ c.className }}<small v-if="c.status !== 'OPEN'"> · 已归档</small>
                </th>
              </tr></thead>
              <tbody>
                <tr v-for="row in rows" :key="row.id">
                  <th scope="row" :class="{ child: row.parentId }"><small>{{ row.code }}</small> {{ row.titleBesideCode }}</th>
                  <td v-for="group in row.cells" :key="group.id">
                    <button :aria-pressed="chapter?.id === row.id && group.id === target?.id"
                      :aria-label="[row.title, group.className, cellLabel(group)].join('，')"
                      :class="{ gap: !group.archived && group.missing.length }" @click="choose(row.id, group.id)">
                      <span v-if="group.rows.length && group.rows.length <= 5" class="meter" aria-hidden="true">
                        <i v-for="r in group.rows" :key="r.point.id" :class="{ filled: r.files.length }" />
                      </span>
                      <span v-else-if="group.rows.length">{{ group.rows.length - group.missing.length }}/{{ group.rows.length }}</span>
                      {{ cellLabel(group) }}
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="no-gap" role="status">{{ hasPoints ? '开放班级暂无已关联知识点的资料缺口。' : '开放班暂无可核对的知识点。请先在目录中建立关联。' }}</p>
          <footer>蓝条代表该班有资料。章和节分别统计直接关联的知识点，跨章节同一知识点也计入。按发布范围核对，不含草稿。</footer>
        </section>
        <aside ref="detail" v-if="chapter" tabindex="-1" aria-label="所选班级的资料详情">
          <div class="detail-tools">
            <button @click="backToGrid" class="back-grid"><el-icon><ArrowUp/></el-icon>返回对照表</button>
            <button v-if="issues.length && (issues.length > 1 || position < 0)" :disabled="saving" @click="nextGap">
              {{ position >= 0 ? (position + 1) + ' / ' + issues.length + '　' : '' }}{{ needsCheck ? '下一项' : '下一处缺口' }}<el-icon><ArrowDown/></el-icon>
            </button>
          </div>
          <template v-if="target && cell">
            <b>{{ target.className }}</b>
            <h2 aria-live="polite">{{ chapter.code }}　{{ chapter.titleBesideCode }}</h2>
            <p v-if="cell.unknown" class="alert">{{ cell.unknown }} 份旧资料的关联无法读取，请先核对。</p>
            <p v-if="!selected && route.query.nodeId !== undefined" role="status" class="stale">这个知识点已不在本节，请重新选择。</p>
            <TeachingSelect v-if="compactTopics" class="topic-picker" label="选择要核对的知识点" :model-value="selected?.point.id"
              placeholder="请选择知识点" :options="cell.rows.map(r => ({ value: r.point.id,
                label: r.point.nodeName + ' · ' + (r.files.length ? r.files.length + ' 份资料' : cell?.archived ? '无资料' : cell?.unknown ? '待核对' : '待补') }))"
              @change="choose(chapter.id, target.id, $event)" />
            <div class="tabs" v-else-if="cell.rows.length">
              <button v-for="r in cell.rows" :key="r.point.id" :aria-pressed="r.point.id === selected?.point.id"
                @click="choose(chapter.id, target.id, r.point.id)">{{ r.point.nodeName }}</button>
            </div>
            <p v-else>这一项还没有直接关联知识点。可在目录里关联，或选择具体小节。</p>
            <div v-if="selected" class="selection" :key="[target.id,chapter.id,selected.point.id].join('-')">
              <RouterLink v-for="f in selected.files" :key="f.id" class="file" :to="preview(f.id, target.status === 'OPEN' ? target.id : undefined)">
                <el-icon><Document /></el-icon>{{ f.resourceTitle }}
              </RouterLink>
              <p v-if="!selected.files.length && !cell.unknown">本班暂未关联「{{ selected.point.nodeName }}」资料。</p>
              <template v-if="target.status === 'OPEN' && !cell.unknown">
                <div v-for="f in otherEditions" :key="f.id" class="paper">
                  <strong>{{ f.resourceTitle }}</strong>
                  <small>版本资料可在教学资源中调整发布范围。</small>
                  <RouterLink :to="{ name: 'teacher-resources', query: { courseId: course.id, resourceId: f.id } }">查看发布范围</RouterLink>
                </div>
                <article v-for="f in candidates" :key="f.id">
                  <div class="paper">
                    <el-icon><Document /></el-icon>
                    <strong>{{ f.resourceTitle }}</strong>
                    <p v-if="f.id === candidates[0]?.id && excerpt">{{ excerpt }}</p>
                    <small v-else>{{ f.fileName }}</small>
                  </div>
                  <div class="direction" aria-label="复用方向">{{ nameOf(f.classId) }} <el-icon><Right /></el-icon> <b>{{ target.className }}</b></div>
                  <RouterLink class="outline" :to="preview(f.id)">预览来源资料</RouterLink>
                  <button class="primary" :disabled="saving" @click="confirmation = f">复用到{{ target.className }}</button>
                </article>
                <RouterLink class="file" :to="{ name: 'teacher-resources', query: { action: 'upload', courseId: course.id,
                  classId: target.id, catalogNodeId: chapter.id, nodeId: selected.point.id } }"><el-icon><Upload /></el-icon>补充资料</RouterLink>
              </template>
              <p v-else-if="target.status !== 'OPEN'">班级已归档，仅可查看资料。</p>
              <RouterLink v-else class="file" :to="{ path: '/teacher/resources', query: { courseId: course.id, classId: target.id } }">核对资料关联</RouterLink>
            </div>
          </template>
          <p v-else>原教学班已不可用，请从对照表重新选班。</p>
          <RouterLink class="back" :to="catalogLink">回到本节备课</RouterLink>
        </aside>
      </div>
    </template>
    <el-dialog :model-value="!!confirmation" title="确认复用资料" width="480px" :show-close="!saving"
      :close-on-click-modal="!saving" :close-on-press-escape="!saving" @close="confirmation = undefined">
      <template v-if="confirmation && target">
        <strong>{{ confirmation.resourceTitle }}</strong>
        <p>{{ nameOf(confirmation.classId) }} → {{ target.className }}</p>
        <p>将一并关联 {{ linkedIds(confirmation.knowledgeNodeIdsJson)?.map(id => graph.find(n => n.id === id)?.nodeName || '待核对').join('、') }}</p>
        <p>沿用同一文件、目录和下载设置，两班各自管理，观看记录分开统计。</p>
      </template>
      <template #footer>
        <el-button :disabled="saving" @click="confirmation = undefined">取消</el-button>
        <el-button type="primary" :loading="saving" @click="copy">确认加入{{ target?.className }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.compare { padding: var(--page-pad); min-height: 340px; overflow-wrap: anywhere; }
header, .toolbar, .file, .direction, .actions { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
header, .toolbar { justify-content: space-between; }
header { margin-bottom: 12px; }
header > div { min-width: 0; max-width: 100%; }
header .el-button { margin: 0; font-size: 13px; height: 32px; padding-inline: 11px; }
header .teaching-select :deep(.el-select__wrapper) { min-height: 32px; font-size: 13px; padding-block: 4px; }
@media (pointer: coarse) {
  header .el-button, header .teaching-select :deep(.el-select__wrapper) { min-height: 40px; }
}
h2 { margin: 0; }
h2 { font-size: 16px; font-weight: 600; }

.spread { display: grid; grid-template-columns: minmax(0, 1fr) minmax(300px, 29%); gap: 16px; align-items: start; }
section, aside { background: white; border: 1px solid var(--line); border-radius: 13px; min-width: 0; overflow: hidden; }
.toolbar, aside { padding: 12px 16px; }
button:where(:not(.el-button)) { color: var(--muted); border: none; background: none; }
button:where(:not(.el-button)):hover, a:hover { color: var(--blue-dark); background: var(--soft); }
.segment { background: var(--wash); padding: 4px; border-radius: 8px; }
.segment button { padding: 6px 12px; font-size: 13px; border-radius: 5px; }
.segment button[aria-pressed=true] { color: var(--blue); background: white; box-shadow: 0 1px 4px #15204620; }
.scroller { overflow: auto; max-height: max(340px, calc(100dvh - 270px)); }
table { border-spacing: 0; width: 100%; text-align: left; }
td, th { padding: 0; border-top: 1px solid var(--line); border-right: 1px solid var(--line); min-width: 151px; height: 49px; }
th { padding: 10px 14px; font-weight: 500; }
th:first-child { min-width: 190px; position: sticky; left: 0; z-index: 1; background: white; }
thead th, thead th:first-child { background: var(--wash); color: var(--muted); position: sticky; top: 0; z-index: 2; font-size: 13px; }
thead th:first-child { z-index: 3; }
th.child { padding-left: 32px; }
small, p, footer { font-size: 13px; color: var(--muted); line-height: 1.75; }
th small { margin-right: 7px; }
td button { display: flex; align-items: center; gap: 10px; text-align: left; padding: 9px 14px; width: 100%; height: 100%; }
td button:focus-visible { outline-offset: -4px; }
.gap, .alert { color: #905118; background: #fff9ed; }
td button[aria-pressed=true], th.pinned { color: var(--blue); background: var(--soft); }
td button[aria-pressed=true] { box-shadow: inset 0 0 0 2px var(--blue); font-weight: 600; }
.meter { display: flex; gap: 3px; }
.meter i { width: 14px; height: 7px; border-radius: 2px; background: #dae1ef; }
.meter i.filled { background: #6489df; }
footer, .back { display: block; border-top: 1px solid var(--line); padding: 16px 22px; }
.no-gap { padding: 22px; }
.stale { padding: 12px 16px; background: #fff8ea; color: #85490e; margin: 0 0 10px; }
aside:focus-visible { outline-offset: -3px; }
aside b, a { color: var(--blue); text-decoration: none; }
aside h2 { font-size: 21px; margin: 10px 0; }
header .teaching-select { --picker-width: 282px; }
.teaching-select.topic-picker { width: 100%; }
.paper + .paper, .paper + article { margin-top: 12px; }
.tabs { display: flex; flex-wrap: wrap; gap: 16px; border-bottom: 1px solid var(--line); }
.tabs button { padding: 12px 0; border-bottom: 3px solid transparent; }
.tabs button[aria-pressed=true] { border-color: var(--blue); color: var(--blue); font-weight: 600; }
.file { padding: 13px 0; }
.paper { display: grid; gap: 5px; padding: 18px; background: var(--soft); border-radius: 8px; }
.paper p { margin: 4px 0 0; font-size: 13px; display: -webkit-box; -webkit-line-clamp: 4; -webkit-box-orient: vertical; overflow: hidden; }
.paper .el-icon { color: var(--blue); font-size: 26px; }
.direction { font-size: 13px; margin: 14px 0; }
.outline, .primary { display: block; padding: 10px; text-align: center; width: 100%; border-radius: 7px; margin-bottom: 9px; border: 1px solid var(--line); }
.primary { background: var(--blue); color: white; }
.primary:hover { background: var(--blue-dark); color: white; }
.back { text-align: center; padding-bottom: 0; margin-top: 10px; }
@container (max-width: 865px) { .spread { grid-template-columns: minmax(0,1fr); } }
@container (max-width: 560px) {
  .toolbar, aside { padding: 16px; }
  .segment button { padding: 7px 9px; }
  th.child { padding-left: 13px; }
  td, th, th:first-child { min-width: 113px; padding: 8px; font-size: 13px; }
  td { padding: 0; }
  td button { flex-direction: column; align-items: start; padding: 10px; }
}
.title-line, .detail-tools, .detail-tools button { display: flex; align-items: center; gap: 8px; }
.title-line { gap: 14px; }
.toolbar small { display: block; margin-top: 4px; }
.toolbar { padding-block: 11px; }

.scroller { scroll-padding: 64px 0 0 190px; }
.scroller:focus-visible { outline-offset: -3px; }
aside { scroll-margin-top: 12px; padding: 18px 20px; }
aside h2 { margin: 6px 0; font-size: 19px; }
.detail-tools { justify-content: space-between; flex-wrap: wrap; }
.detail-tools button { padding: 7px 8px; margin: -3px 0 12px auto; color: var(--blue); background: var(--wash); font-size: 13px; border-radius: 6px; }
.detail-tools .back-grid { display: none; margin-left: 0; }
.direction { flex-wrap: wrap; gap: 6px; }
.direction > i { color: var(--blue); }
.paper { background: var(--wash); padding: 15px; }
.paper > .el-icon { font-size: 18px; }
.tabs { gap: 12px; }
.tabs button, td button, .segment button, .primary, .outline, .file { transition: background-color .14s, color .14s, box-shadow .14s; }
.segment { display: flex; flex-wrap: wrap; }
.segment button { min-height: 34px; }
td button:hover { box-shadow: inset 0 0 0 1px #88a6eb; }
.primary:disabled { opacity: .7; }
@media (prefers-reduced-motion: no-preference) {
  .selection { animation: show-detail .16s ease-out; }
  @keyframes show-detail { from { opacity: .55; transform: translateY(3px); } }
}
@container (max-width: 865px) {
  .detail-tools .back-grid { display: flex; }
  .detail-tools button { min-height: 38px; }
  .scroller { max-height: 52dvh; }
}
@container (max-width: 560px) {
  .scroller { scroll-padding-left: 113px; }
  .toolbar { padding: 14px; }
  .segment { flex: 1 0 100%; }
  .segment button { flex: 1; white-space: nowrap; }
  .paper { padding: 12px; }
}
</style>
