<script setup lang="ts">
import { computed } from 'vue'
import { Link, Picture, VideoPlay } from '@element-plus/icons-vue'

const props = defineProps<{ type: string; name: string }>()
const mark = computed(() => {
  if (props.type === 'WORD') return 'DOC'
  if (props.type !== 'CODE') return props.type
  const ext = props.name.split('.').at(-1)
  return ext && /^[a-z0-9]{1,5}$/i.test(ext) ? ext.toUpperCase() : 'CODE'
})
</script>

<template>
  <span class="resource-mark" :class="type.toLowerCase()" aria-hidden="true">
    <el-icon v-if="type === 'VIDEO'" :size="23"><VideoPlay /></el-icon>
    <el-icon v-else-if="type === 'IMAGE'" :size="23"><Picture /></el-icon>
    <el-icon v-else-if="type === 'LINK'" :size="23"><Link /></el-icon>
    <template v-else>
      <svg viewBox="0 0 38 44" fill="none">
        <path d="M7 1h16l13 13v25a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V5a4 4 0 0 1 4-4Z" fill="currentColor" opacity=".1"/>
        <path d="M7 1h16l13 13v25a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V5a4 4 0 0 1 4-4Z" stroke="currentColor" opacity=".2"/>
        <path d="M23 1v9a4 4 0 0 0 4 4h9Z" fill="currentColor" opacity=".32"/>
        <path d="M10 11h6m-6 5h10" stroke="currentColor" opacity=".5" stroke-linecap="round" stroke-width="1.5" />
      </svg>
      <span :class="{ compact: mark.length > 4 }">{{ mark }}</span>
    </template>
  </span>
</template>

<style scoped>
.resource-mark { display: inline-grid; position: relative; place-items: center; width: 38px; height: 44px; flex: none; color: var(--blue) }
.resource-mark svg { display: block; width: 100%; height: 100% }
.resource-mark > span {
  position: absolute; left: 0; bottom: 7px; font: 700 10px/16px system-ui, sans-serif;
  min-width: 30px; padding: 0 3px; text-align: center; border-radius: 3px;
  box-sizing: border-box; display: grid; color: white; background: var(--badge, var(--blue));
}
.resource-mark > span.compact { font-size: 9px }
.pdf { --badge: #b3473a; color: var(--badge) }
.ppt { --badge: #b85316; color: var(--badge) }
.word { --badge: var(--muted); color: var(--badge) }
.video, .image, .link { border-radius: 9px; background: var(--soft) }
.video { color: #4964ae; background: #edf1fb }
.link { color: var(--muted); background: var(--wash) }
</style>
