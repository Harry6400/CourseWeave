<script setup lang="ts">
import { nextTick, ref, shallowRef, watch } from 'vue'
import { ArrowRight, RefreshRight } from '@element-plus/icons-vue'
import { getNodeUsage, type NodeUsageResult } from '../api/nodeUsage'
import { citationRoute, hasMoreConfirmed, usageMatches } from '../flow/citation'
import { focusCitation } from '../flow/citationReturn'

const props = defineProps<{ courseId: number; nodeId: number; graphVersion: number; classId?: number; returnLink?: string }>()
const panel = ref<HTMLElement>()
const result = shallowRef<NodeUsageResult>()
const error = ref('')
const attempt = ref(0)

watch(
  () => [props.courseId, props.nodeId, props.graphVersion, attempt.value, props.classId] as const,
  async ([course, node, version, , room], _, onCleanup) => {
    const returning = props.returnLink
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    result.value = undefined
    error.value = ''
    try {
      const { data } = await getNodeUsage(course, node, version, controller.signal, room)
      if (controller.signal.aborted) return
      if (!usageMatches(data, props, node)) throw Error('请刷新图谱后重新核对')
      result.value = room == null ? data : {
        ...data,
        materials: data.materials.filter(file => file.visibleTo.some(item => item.id === room))
          .map(file => ({ ...file, visibleTo: file.visibleTo.filter(item => item.id === room) })),
        designs: data.designs.filter(item => item.classId === room && item.classOpen),
        references: data.references.filter(item => item.classId === room),
      }
    } catch (e) {
      if (!controller.signal.aborted) {
        const status = (e as { response?: { status?: number } })?.response?.status
        error.value =
          status === 409
            ? '图谱已更新，请刷新图谱'
            : status === 403
              ? '无权查看本课程'
              : e instanceof Error && !status
                ? e.message
                : '暂时无法读取使用情况'
      }
    }
    if (returning && !controller.signal.aborted) {
      await nextTick()
      if (!controller.signal.aborted) focusCitation(panel.value, returning)
    }
  },
  { immediate: true },
)

function versionLabel(version: number) {
  if (version < 0) return '版本未知'
  return 'V' + version + (version === props.graphVersion ? '' : ' · 旧版')
}
</script>

<template>
  <section ref="panel" class="usage" aria-label="知识点使用情况" tabindex="-1">
    <div class="usage-head">
      <strong>{{ classId ? '本班使用情况' : '使用情况' }}</strong>
      <span>图谱 V{{ graphVersion }}</span>
      <button v-if="result" type="button" aria-label="刷新使用情况" title="刷新使用情况" @click="attempt++">
        <el-icon><RefreshRight /></el-icon>
      </button>
    </div>
    <div v-if="error" role="alert" class="usage-state">
      {{ error }}<button type="button" @click="attempt++">重试</button>
    </div>
    <div v-else-if="!result" class="usage-state" role="status">正在核对关联内容…</div>
    <template v-else>
      <div v-if="result.partial" class="usage-state partial" role="status">
        仅列出部分记录，改动前请再核对本课内容。
      </div>
      <div
        v-else-if="!result.materials.length && !result.designs.length && !result.references.length"
        class="usage-state"
      >
        暂无关联资料、已保存设计或开放班引用。
      </div>
      <details v-if="result.materials.length" open>
        <summary>
          <el-icon><ArrowRight /></el-icon>教学资料<b>{{ result.materials.length }}</b>
        </summary>
        <div v-for="file in result.materials" :key="file.id" class="usage-entry">
          <div>
            {{ file.title }} <small>第 {{ file.revision }} 版</small>
          </div>
          <small>{{
            file.visibleTo.length
              ? '可见 · ' + file.visibleTo.map((g) => g.name).join('、')
              : '当前无开放班可见'
          }}</small>
          <template v-if="file.confirmed.length">
            <div v-for="(p, i) in file.confirmed" :key="i" class="usage-proof">
              <span>已确认 · {{ p.location }}{{ p.second == null ? '' : ' · ' + p.second + ' 秒' }}</span>
              <div>{{ p.quote }}</div>
              <RouterLink v-if="classId" :to="citationRoute({courseId, classId, graphVersion}, nodeId, file, p)"
                :aria-label="'定位本班原文 · ' + file.title + ' #' + file.id + ' · ' + p.location">定位本班原文</RouterLink>
            </div>
            <RouterLink v-if="classId && hasMoreConfirmed(file, result.partial)"
              :to="citationRoute({courseId, classId, graphVersion}, nodeId, file)">
              核对本版全部引文
            </RouterLink>
          </template>
          <small v-else>已关联，暂无确认片段</small>
        </div>
      </details>
      <details v-if="result.designs.length">
        <summary>
          <el-icon><ArrowRight /></el-icon>教学设计<b>{{ result.designs.length }}</b>
        </summary>
        <div v-for="(item, i) in result.designs" :key="i" class="usage-entry">
          <div>{{ item.title || '未命名设计' }}</div>
          <small
            >{{ item.className }}{{ item.classOpen ? '' : '（已归档班）' }} ·
            {{ item.archived ? '归档' : '草稿' }} · {{ versionLabel(item.graphVersion) }}</small
          >
        </div>
      </details>
      <details v-if="result.references.length">
        <summary>
          <el-icon><ArrowRight /></el-icon>开放班引用<b>{{ result.references.length }}</b>
        </summary>
        <div v-for="item in result.references" :key="item.id" class="usage-entry">
          {{ item.className }} <small>引用 #{{ item.id }} · {{ versionLabel(item.graphVersion) }}</small>
        </div>
      </details>
    </template>
  </section>
</template>

<style scoped>
.usage {
  color: var(--blue-dark);
  background: white;
  font-size: 13px;
  line-height: 1.55;
  overflow-wrap: anywhere;
  min-width: 0;
}
.usage-head,
summary,
button,
.usage-state {
  display: flex;
  align-items: center;
  gap: 6px;
}
.usage-head {
  padding: 6px 0 9px;
}
.usage-head strong {
  font-size: 14px;
  margin-right: auto;
}
.usage-head span,
small,
.usage-state {
  font-size: 12px;
  color: var(--muted);
}
button {
  border: 0;
  padding: 3px;
  cursor: pointer;
  background: transparent;
  color: var(--blue);
  flex-shrink: 0;
}
button:hover {
  background: var(--soft);
  border-radius: 4px;
}
.usage-state {
  padding: 8px 0;
  justify-content: space-between;
}
.partial {
  color: #905714;
}
summary {
  list-style: none;
  border-top: 1px solid var(--line);
  cursor: pointer;
  padding: 9px 0;
}
summary::-webkit-details-marker {
  display: none;
}
summary b {
  margin-left: auto;
  border-radius: 6px;
  padding: 0 7px;
  background: var(--soft);
  font-size: 12px;
}
summary b,
summary:hover,
.usage-proof span {
  color: var(--blue);
}
details[open] summary .el-icon {
  transform: rotate(90deg);
}
.usage-entry {
  margin: 0 0 10px 19px;
}
.usage-entry > small {
  display: block;
}
.usage-proof {
  margin-top: 6px;
  font-size: 12px;
  padding: 6px 9px;
  background: var(--soft);
  border-radius: 6px;
}
</style>
