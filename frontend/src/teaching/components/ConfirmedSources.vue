<script setup lang="ts">
import { inject, nextTick, ref, shallowRef, watch } from 'vue'
import { routerKey } from 'vue-router'
import type { GraphInsight } from '../api/graphInsight'
import { getNodeUsage } from '../api/nodeUsage'
import { citationChoices, citationPosition, usageMatches } from '../flow/citation'
import { focusCitation } from '../flow/citationReturn'

const props = defineProps<{ report: GraphInsight; nodeId: number; returnLink?: string }>()
const router = inject(routerKey, null)
const excerpt = ref<HTMLElement>()
const pageSize = 4
const limit = ref(pageSize)
const sources = shallowRef<ReturnType<typeof citationChoices>>([])
const status = ref('')
watch(
  [() => props.report, () => props.nodeId],
  async ([report, nodeId], _, cleanup) => {
    sources.value = []
    limit.value = pageSize
    const returning = props.returnLink
    const controller = new AbortController()
    cleanup(() => controller.abort())
    status.value = '正在核对本班可见的课件…'
    const { courseId, graphVersion } = report
    try {
      const { data } = await getNodeUsage(courseId, nodeId, graphVersion, controller.signal, report.classId)
      if (controller.signal.aborted) return
      if (!usageMatches(data, report, nodeId)) throw Error('stale')
      sources.value = citationChoices(data, report)
      const partial = data.partial || report.partialMaterials
      status.value = (partial ? '仅核对到部分资料。' : '') +
        (!sources.value.length ? '未核对到本班可见的确认引文，请检查资料版本。' : '')
      if (returning && router) {
        const index = citationPosition(sources.value, router, returning)
        if (index >= 0) limit.value = Math.ceil((index + 1) / pageSize) * pageSize
        else status.value += '上次查看的引文已变化，请重新选择。'
      }
    } catch {
      if (!controller.signal.aborted) status.value = '无法核对本班原文，请刷新并确认图谱版本。'
    }
    if (!returning || controller.signal.aborted) return
    await nextTick()
    if (!controller.signal.aborted) focusCitation(excerpt.value, returning)
  },
  { immediate: true },
)
</script>
<template>
  <div ref="excerpt" class="excerpt" aria-live="polite" tabindex="-1">
    <span v-if="status">{{ status }}</span>
    <div v-for="({ file, place, route, more }, i) in sources.slice(0, limit)" :key="i" class="place">
      <blockquote>{{ place.quote }}</blockquote>
      <RouterLink :to="route">
        {{ file.title }} #{{ file.id }} · 第 {{ file.revision }} 版 · {{ place.location || '核对原文' }}
      </RouterLink>
      <RouterLink v-if="more" :to="more">核对本版全部引文</RouterLink>
    </div>
    <button v-if="sources.length > limit" type="button" @click="limit += pageSize">
      再看 {{ Math.min(pageSize, sources.length - limit) }} 条引文
    </button>
  </div>
</template>
<style scoped>
.excerpt {
  padding: 12px 16px;
  background: var(--soft);
  color: var(--blue-dark);
  border-left: 3px solid #486fd0;
  border-radius: 0 10px 10px 0;
  font-size: 13px;
}
.place + .place, button { margin-top: 12px; }
a + a { display: block; }
blockquote {
  overflow-wrap: anywhere;
  white-space: pre-wrap;
  max-height: 180px;
  overflow: auto;
  margin: 0 0 5px;
}
a {
  color: var(--blue);
}
</style>
