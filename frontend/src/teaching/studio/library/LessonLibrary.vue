<script setup lang="ts">
import { Search, Refresh, Reading } from '@element-plus/icons-vue'
import { taskTypes } from '../lesson'
import LessonPreviewPanel from './LessonPreviewPanel.vue'
import { useLessonShelf, type LibraryScope } from './useLessonShelf'
import type { Selection } from './useLessonHistory'

const props = defineProps<LibraryScope>()
const emit = defineEmits<{ close: []; apply: [selection: Selection] }>()
const {
  tab,
  keyword,
  type,
  latest,
  shelf,
  detail,
  selected,
  archived,
  draft,
  names,
  sources,
  pending,
  loadingError,
  problem,
  checking,
  title,
  prior,
  conflict,
  warnings,
  rows,
  select,
  refresh,
  inspect,
  confirm,
  previousVersion,
  previousDetail,
  comparisonError,
  comparing,
  comparePrevious,
} = useLessonShelf(props, (selection) => emit('apply', selection))
function clearFilters() {
  keyword.value = ''
  type.value = ''
}
function time(iso?: string) {
  if (!iso) return ''
  return new Date(iso).toLocaleString('zh-CN', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
}
</script>
<template>
  <el-drawer
    :model-value="true"
    title="本班教案库"
    class="lesson-shelf"
    size="min(1080px, 100vw)"
    append-to-body
    @close="emit('close')"
  >
    <template #header="{ titleId }">
      <header>
        <el-icon :size="22"><Reading /></el-icon>
        <h2 :id="titleId">本班教案库</h2>
        <span>{{ room }}</span>
      </header>
    </template>
    <div class="workspace">
      <section class="library-nav" aria-label="查找教案">
        <el-radio-group v-model="tab" aria-label="教案范围" :disabled="pending === 'check'">
          <el-radio-button value="versions"
            >留存版本{{ shelf ? ' · ' + shelf.items.length : '' }}</el-radio-button
          >
          <el-radio-button value="lessons">本班课次 · {{ book.designs.length }}</el-radio-button>
        </el-radio-group>
        <el-input
          v-model="keyword"
          :prefix-icon="Search"
          placeholder="按标题或知识点查找"
          aria-label="查找教案"
          :disabled="!!pending"
          clearable
        />
        <div class="filters">
          <select v-model="type" aria-label="课次类型" :disabled="!!pending">
            <option value="">全部类型</option>
            <option v-for="(label, key) in taskTypes" :key="key" :value="key">{{ label }}</option>
          </select>
          <el-checkbox v-if="tab === 'versions'" :disabled="!!pending" v-model="latest">仅看最新</el-checkbox>
          <el-button circle :icon="Refresh" aria-label="刷新教案库" :disabled="!!pending" @click="refresh" />
        </div>
        <div v-if="pending === 'list'" aria-live="polite">正在加载本班教案…</div>
        <div v-else-if="tab === 'versions' && loadingError" class="warn" role="alert">
          {{ loadingError }} <el-button link type="primary" @click="refresh">重试</el-button>
        </div>
        <div v-else-if="!rows.length" class="empty">
          <template v-if="keyword || type">
            没有符合条件的教案。
            <el-button link type="primary" @click="clearFilters">清空筛选</el-button>
          </template>
          <template v-else-if="tab === 'versions'">本班还没有留存版本。</template>
          <template v-else>本班还没有归档课次。</template>
        </div>
        <div v-else class="entries">
          <button
            class="entry"
            v-for="item in rows"
            :key="item.key"
            :aria-pressed="item.key === selected?.key"
            :disabled="pending === 'check'"
            @click="select(item)"
          >
            <span class="meta"
              >{{ taskTypes[item.type] }} · 图谱 V{{ item.graphVersion }}
              <strong v-if="item.edition">第 {{ item.edition }} 版</strong>
            </span>
            <b>{{ item.title }}</b>
            <small
              >{{ item.topics.slice(0, 2).join('、') || '无知识点'
              }}{{ item.topics.length > 2 ? ' 等 ' + item.topics.length + ' 点' : '' }}</small
            >
            <small v-if="item.savedAt">{{ time(item.savedAt) }}</small>
          </button>
        </div>
        <small v-if="shelf && tab === 'versions'" class="limit">
          已用 {{ shelf.items.length }} / {{ shelf.limit }} 个版本 · 内容容量
          {{ Math.ceil((shelf.usedChars * 100) / shelf.maxChars) }}%
        </small>
      </section>
      <section class="reader" aria-label="教案预览">
        <div v-if="pending === 'preview'" class="empty" aria-live="polite">正在核对图谱及本班附件…</div>
        <div v-else-if="!draft && problem" class="warn" role="alert">
          {{ problem }}
          <el-button v-if="selected" link type="primary" @click="select(selected)">重新预览</el-button>
        </div>
        <div v-else-if="!draft || !selected" class="intro">
          <el-icon :size="36"><Reading /></el-icon>
          <h3>把一节课留给下次用</h3>
          <p>
            在任务设计中填写标题、关联知识点，点击「留存版本」保存当时的教学内容。以后可以对照不同版本，取一份副本备课。
          </p>
          <p>点击「归档并新建」还会把完整设计移入本班课次，之后可继续编辑。</p>
          <el-button @click="emit('close')">返回教学设计</el-button>
        </div>
        <template v-else>
          <div class="reading" :key="selected.key">
            <div class="meta">
              {{ taskTypes[draft.type] }} · 图谱 V{{ draft.graphVersion }}
              <span v-if="selected.edition">第 {{ selected.edition }} 版 · {{ time(selected.savedAt) }}</span>
              <span v-else>本班归档课次</span>
            </div>
            <h3>{{ selected.title }}</h3>
            <div class="warn" v-if="warnings.length">
              <div v-for="warning in warnings" :key="warning">{{ warning }}</div>
            </div>
            <LessonPreviewPanel
              :value="draft"
              :current="book.draft"
              :detail="detail"
              :names="names"
              :sources="sources"
              :previous-edition="previousVersion?.edition"
              :previous="previousDetail"
              :comparing="comparing"
              :comparison-error="comparisonError"
              @previous="comparePrevious"
            />
          </div>
          <footer>
            <div v-if="conflict" class="warn" role="alert">{{ conflict }}</div>
            <template v-else-if="checking">
              <el-input
                v-if="!archived?.title.trim()"
                v-model="title"
                maxlength="120"
                aria-label="新课次标题"
                :disabled="pending === 'check'"
                placeholder="填写新课次标题"
                show-word-limit
              />
              <p v-if="prior">「{{ prior }}」将保留在本班课次中，保存前可撤销此次切换。</p>
              <p v-else>仅填入编辑区，不会自动保存或发布。</p>
              <div class="warn" role="alert" v-if="warnings.length">{{ warnings.join(' ') }}</div>
              <div v-if="problem" role="alert" class="warn">{{ problem }}</div>
              <div class="buttons">
                <el-button :disabled="pending === 'check'" @click="checking = false">取消</el-button>
                <el-button type="primary" :loading="pending === 'check'" @click="confirm">
                  {{ archived ? '确认切换课次' : '确认使用副本' }}
                </el-button>
              </div>
            </template>
            <template v-else>
              <p v-if="archived">切换回本班原课次，保留这份设计的原有时间与教师记录。</p>
              <p v-else>副本不沿用开放时间、学生代号、口试结论与已核对标记。原版本保持不变。</p>
              <div v-if="problem" class="warn" role="alert">{{ problem }}</div>
              <div class="buttons">
                <el-button type="primary" @click="inspect">{{
                  archived ? '继续备课' : '以此版本新建课次'
                }}</el-button>
              </div>
            </template>
          </footer>
        </template>
      </section>
    </div>
  </el-drawer>
</template>
<style scoped>
:global(.el-drawer.lesson-shelf) {
  --el-color-primary: #11766c;
  --el-color-primary-light-9: #e8f7f3;
  color: #1b3541;
}
:global(.lesson-shelf > .el-drawer__header) {
  margin: 0;
  padding: 18px 22px;
  border-bottom: 1px solid #e0e9ea;
}
:global(.lesson-shelf > .el-drawer__body) {
  padding: 0;
  min-height: 0;
}
header,
.meta,
.buttons,
.filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
header {
  color: #126e63;
  min-width: 0;
  flex: 1;
}
h2,
h3 {
  margin: 0;
  color: #1b3541;
}
h2 {
  font-size: 18px;
}
h3 {
  font-size: 21px;
  line-height: 1.45;
  margin: 8px 0 16px;
}
header span {
  color: #526773;
  overflow-wrap: anywhere;
  font-size: 13px;
}
.workspace {
  display: grid;
  grid-template-columns: 320px minmax(0, 1fr);
  height: 100%;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.library-nav,
.reader {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.library-nav {
  gap: 12px;
  background: #f5f8f9;
  padding: 18px;
  border-right: 1px solid #e0e9ea;
}
.library-nav :deep(.el-radio-button__inner) {
  padding-inline: 11px;
  font-size: 13px;
}
.filters select {
  min-width: 114px;
  height: 32px;
  border: 1px solid #cbd8dc;
  border-radius: 5px;
  padding-inline: 8px;
  background: #fff;
  color: #37505d;
  font: inherit;
}
.filters .el-button {
  margin-left: auto;
}
.entries,
.reading {
  flex: 1;
  overflow: auto;
  min-height: 0;
  scrollbar-width: thin;
}
.entry {
  cursor: pointer;
  display: block;
  width: 100%;
  text-align: left;
  font: inherit;
  color: inherit;
  background: #fff;
  border: 1px solid #dde7e8;
  padding: 12px;
  border-radius: 10px;
  margin-bottom: 8px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}
.entry:hover,
.entry:focus-visible {
  border-color: #39a397;
}
.entry[aria-pressed='true'] {
  border-color: #278b7c;
  box-shadow: inset 3px 0 #278b7c;
  background: #effaf6;
}
.entry b,
.entry small {
  display: block;
  margin-top: 4px;
}
.entry small,
.meta,
.limit {
  color: #526975;
  font-size: 12px;
}
.meta {
  justify-content: space-between;
}
.meta strong {
  color: #11685d;
  font-size: 12px;
  font-weight: 600;
}
.intro,
.empty {
  margin: auto;
  padding: 20px 14px;
  max-width: 390px;
  line-height: 1.65;
}
.intro .el-icon {
  color: #12776d;
}
.reading {
  padding: 22px 24px;
  overscroll-behavior: contain;
}
.reader > .warn {
  margin: 24px;
}
.warn {
  color: #824807;
  background: #fff5e4;
  font-size: 13px;
  padding: 8px 12px;
  border-radius: 7px;
  line-height: 1.6;
  margin-bottom: 8px;
}
footer {
  padding: 14px 24px;
  border-top: 1px solid #e0e9ea;
  max-height: 55%;
  overflow: auto;
}
footer p,
.intro p {
  font-size: 13px;
  color: #4b6371;
  line-height: 1.6;
  margin: 6px 0 10px;
}
.buttons {
  justify-content: flex-end;
}
.buttons .el-button {
  margin-left: 0;
}
@media (max-width: 720px) {
  .workspace {
    display: block;
    height: auto;
  }
  .library-nav {
    border-right: 0;
    border-bottom: 1px solid #e0e9ea;
    padding: 14px;
    gap: 8px;
  }
  .entries {
    flex: none;
    max-height: 24vh;
  }
  .reading {
    padding: 16px;
    overflow: visible;
  }
  footer {
    max-height: none;
    padding: 12px 16px;
  }
  .reader {
    display: block;
  }
}
</style>
