<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowLeft, ArrowRight, Connection, Refresh, Share } from '@element-plus/icons-vue'
import { relations } from '../topology'
import { useGraphRecovery } from './useGraphRecovery'

const open = defineModel<boolean>({ required: true })
const props = defineProps<{ courseId: number; version: number }>()
const emit = defineEmits<{ restored: [focusNodeId?: number] }>()
const {
  page,
  selected,
  preview,
  confirmed,
  pageNumber,
  reading,
  saving,
  error,
  permitted,
  load,
  turn,
  inspect,
  review,
  restore,
} = useGraphRecovery(props, open, (result) => {
  ElMessage.success('已恢复到图谱 V' + result.graphVersion)
  if (result.nodeId != null) emit('restored', result.nodeId)
  else emit('restored')
})

const count = ref(20)
const onlyConflicts = ref(false)
const cancel = ref<HTMLButtonElement>()
const reviewButton = ref<HTMLButtonElement>()
const conflicts = computed(() => preview.value?.edges.filter((edge) => edge.problem) ?? [])
const edges = computed(() => (onlyConflicts.value ? conflicts.value : (preview.value?.edges ?? [])))
const impact = computed(() =>
  preview.value?.node
    ? '知识点 #' +
      preview.value.node.id +
      (preview.value.edges.length ? ' 和 ' + preview.value.edges.length + ' 条关系' : '')
    : '这条关系',
)

watch(preview, () => {
  count.value = 20
  onlyConflicts.value = false
})
watch(confirmed, (value, old) => {
  if (value) void nextTick(() => cancel.value?.focus())
  else if (old && preview.value === old) void nextTick(() => reviewButton.value?.focus())
})

function date(value: string) {
  const time = new Date(value)
  if (Number.isNaN(time.getTime())) return '时间未知'
  return time.toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
}

function relation(type: string) {
  const name = type === 'PRECEDES' ? 'PREREQUISITE' : type
  return Object.hasOwn(relations, name) ? relations[name] : name
}
</script>

<template>
  <el-dialog
    v-model="open"
    title="最近删除"
    class="cw-recovery"
    append-to-body
    width="min(860px,96vw)"
    top="5vh"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    destroy-on-close
  >
    <div class="recovery">
      <div class="scope">
        <span>课程 #{{ courseId }}　图谱 V{{ version }} · 仅列出尚未恢复的记录</span>
        <button type="button" :disabled="saving || reading === 'page'" @click="load()">
          <el-icon><Refresh /></el-icon>重新读取
        </button>
      </div>
      <p v-if="reading === 'page'" role="status" class="standalone">正在读取删除记录…</p>
      <p v-else-if="error && !page" role="alert" class="standalone warning">{{ error }}</p>
      <p v-else-if="page && !page.items.length" class="standalone" role="status">
        {{ pageNumber === 1 ? '本课程暂无可恢复的删除记录。' : '此页已无记录，请返回上一页。' }}
      </p>
      <div v-else-if="page" class="columns">
        <nav aria-label="删除记录" :key="pageNumber">
          <button
            v-for="item in page.items"
            :key="item.id"
            type="button"
            class="entry"
            :aria-pressed="selected === item.id"
            :disabled="saving"
            @click="inspect(item)"
          >
            <span>
              <el-icon><component :is="item.kind === 'NODE' ? Share : Connection" /></el-icon>
              {{ item.kind === 'NODE' ? '知识点' : '关系' }} · V{{ item.removedVersion }}
              <time :datetime="item.removedAt">{{ date(item.removedAt) }}</time>
            </span>
            <strong>{{ item.label }}</strong>
            <small v-if="item.kind === 'NODE'">同时删除 {{ item.edgeCount }} 条关系</small>
          </button>
        </nav>

        <section aria-label="恢复预览" class="detail" :key="selected">
          <p v-if="reading === 'preview'" role="status">正在检查节点和连线…</p>
          <p v-else-if="error" role="alert" class="warning">{{ error }}</p>
          <template v-else-if="preview">
            <small>恢复预览 · 删除于 V{{ preview.summary.removedVersion }}</small>
            <h3>{{ preview.node?.name || preview.summary.label }}</h3>
            <template v-if="preview.node">
              <p class="meta">
                原编号 #{{ preview.node.id }}
                <span v-if="preview.node.code"> · {{ preview.node.code }}</span>
                <span v-if="preview.node.parent"> · 上级 {{ preview.node.parent }}</span>
              </p>
              <p v-if="preview.node.description">{{ preview.node.description }}</p>
            </template>
            <div v-if="!permitted" role="alert" class="warning">
              <strong>暂不能恢复</strong>
              <p v-for="(problem, i) in preview.problems" :key="i">{{ problem }}</p>
              <p v-if="conflicts.length">
                有 {{ conflicts.length }} 条关系冲突。请先处理冲突，再重新核对整组内容。
              </p>
              <p v-if="!conflicts.length && !preview.problems.length">
                无法完整核对这次删除。请刷新图谱并重新检查。
              </p>
            </div>
            <div v-else class="safe">
              恢复原编号，保留其他编辑。{{
                preview.node ? '仅包含该知识点及随它删除的关系。' : '只恢复选中的关系。'
              }}
            </div>

            <div class="relation-head">
              <strong>关系 · {{ preview.edges.length }}</strong>
              <label v-if="conflicts.length">
                <input data-teaching-field v-model="onlyConflicts" type="checkbox" @change="count = 20" />只看冲突
              </label>
            </div>
            <p v-if="!preview.edges.length">本次没有可预览的关系。</p>
            <div v-for="edge in edges.slice(0, count)" :key="edge.id" class="link-row">
              <div class="link">
                <span>{{ edge.source }}</span>
                <small
                  >{{ relation(edge.relationType) }} {{ edge.relationType === 'RELATED' ? '↔' : '→' }}</small
                >
                <span>{{ edge.target }}</span>
              </div>
              <p v-if="edge.problem" class="problem">{{ edge.problem }}</p>
            </div>
            <button v-if="count < edges.length" type="button" class="more" @click="count += 20">
              查看更多关系（已显示 {{ count }} / {{ edges.length }}）
            </button>
          </template>
        </section>
      </div>

      <div v-if="confirmed" class="decision">
        <div role="status">
          <strong>确认恢复「{{ confirmed.summary.label }}」？</strong>
          <p>将恢复{{ impact }}。如有冲突，本次不会写入任何内容。</p>
        </div>
        <div class="actions">
          <button type="button" class="primary" :disabled="saving" @click="restore">
            {{ saving ? '正在恢复…' : '确认恢复' }}
          </button>
          <button ref="cancel" type="button" :disabled="saving" @click="confirmed = undefined">返回预览</button>
        </div>
      </div>
      <div v-else class="bottom">
        <div class="pages" v-if="page && (page.more || pageNumber > 1)">
          <button type="button" aria-label="上一页" :disabled="pageNumber === 1" @click="turn(-1)">
            <el-icon><ArrowLeft /></el-icon>
          </button>
          <span>第 {{ pageNumber }} 页</span>
          <button type="button" aria-label="下一页" :disabled="!page.more" @click="turn(1)">
            <el-icon><ArrowRight /></el-icon>
          </button>
        </div>
        <div class="actions">
          <button type="button" @click="open = false">关闭</button>
          <button
            ref="reviewButton"
            v-if="preview"
            type="button"
            class="primary"
            :disabled="!permitted"
            @click="review"
          >
            核对恢复
          </button>
        </div>
      </div>
    </div>
  </el-dialog>
</template>

<style scoped>
:global(.el-dialog.cw-recovery) {
  border-radius: 15px;
  padding: 20px;

}
.recovery {
  color: var(--ink);
  line-height: 1.6;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.recovery p {
  margin: 5px 0;
}
.recovery button {
  display: inline-flex;
  gap: 6px;
  align-items: center;
  justify-content: center;
  padding: 7px 13px;
  border: 1px solid #ced9ed;
  border-radius: 8px;
  color: #394968;
  font: inherit;
  background: #fff;
  cursor: pointer;
}
.recovery button:not(:disabled):hover {
  border-color: var(--blue);
  color: var(--blue);
  background: var(--soft);
}
.recovery button:focus-visible,
.recovery input:focus-visible {
  outline: 2px solid var(--blue);
  outline-offset: 2px;
}
.recovery button:disabled {
  opacity: 0.52;
  cursor: not-allowed;
}
.recovery button.primary {
  color: white;
  background: var(--blue);
  border-color: var(--blue);
}
.recovery button.primary:hover:not(:disabled) {
  background: var(--blue-dark);
  color: white;
}
.scope,
.bottom,
.pages,
.actions,
.decision,
.relation-head,
.entry span {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}
.scope,
.bottom,
.decision,
.relation-head {
  justify-content: space-between;
}
.scope,
.recovery small,
.meta,
.pages {
  color: var(--muted);
  font-size: 13px;
}
.scope {
  margin-bottom: 12px;
}
.scope button,
.pages button,
.recovery .more {
  color: var(--blue);
  padding: 5px 9px;
  font-size: 13px;
}
.columns {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.65fr);
  gap: 20px;
}
.columns nav,
.detail {
  max-height: min(50vh, 460px);
  overflow: auto;
  scrollbar-width: thin;
  overscroll-behavior: contain;
  padding: 4px;
}
.columns nav {
  display: flex;
  flex-direction: column;
  gap: 5px;
  border-radius: 10px;
  background: var(--wash);
}
.columns button.entry {
  display: grid;
  align-content: center;
  justify-content: stretch;
  gap: 3px;
  border-color: transparent;
  padding: 10px 12px;
  text-align: left;
  background: transparent;
  flex-shrink: 0;
}
.columns button.entry[aria-pressed='true'] {
  background: var(--soft);
  border-color: #849fdf;
  color: var(--blue);
}
.entry span {
  font-size: 12px;
  color: var(--muted);
  gap: 5px;
}
.entry time {
  margin-left: auto;
}
.entry strong {
  line-height: 1.5;
  overflow-wrap: anywhere;
}
.entry small {
  font-size: 12px;
}
.detail h3 {
  margin: 4px 0;
  font-size: 19px;
  color: var(--ink);
  line-height: 1.5;
}
.detail .safe,
.warning,
.decision {
  padding: 10px 13px;
  margin: 12px 0;
  border-radius: 9px;
}
.detail .safe,
.decision {
  color: var(--blue-dark);
  background: var(--soft);
}
.warning,
.problem {
  color: #884a09;
  background: #fff6e5;
}
.recovery .standalone {
  padding: 42px 16px;
  text-align: center;
}
.relation-head {
  margin-top: 15px;
}
.relation-head label {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  font-size: 13px;
  cursor: pointer;
}
.relation-head input {
  accent-color: var(--blue);
}
.link-row {
  padding: 10px 0;
  border-bottom: 1px solid var(--line);
}
.link {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  gap: 9px;
  align-items: center;
}
.link small {
  background: var(--wash);
  color: #394968;
  padding: 3px 8px;
  border-radius: 6px;
  text-align: center;
}
.link span:first-child {
  text-align: right;
}
.recovery .problem {
  padding: 4px 8px;
  font-size: 13px;
  border-radius: 6px;
}
.recovery .more {
  margin-top: 10px;
}
.bottom {
  padding-top: 14px;
  border-top: 1px solid var(--line);
  margin-top: 14px;
}
.actions {
  margin-left: auto;
}
.decision {
  margin-bottom: 0;
}
.decision > div:first-child {
  flex: 1 1 310px;
  min-width: 0;
}
.decision p {
  font-size: 13px;
  margin: 2px 0 0;
}
@media (max-width: 680px) {
  :global(.el-dialog.cw-recovery) {
    padding: 14px;
  }
  .columns {
    grid-template-columns: 100%;
    gap: 10px;
  }
  .columns nav {
    max-height: 22vh;
  }
  .detail {
    max-height: 35vh;
  }
  .entry time {
    margin-left: auto;
  }
  .columns button.entry {
    padding: 7px 10px;
  }
  .scope {
    gap: 5px;
  }
  .recovery button {
    padding: 6px 10px;
  }
}
</style>
