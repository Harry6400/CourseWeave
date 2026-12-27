<script setup lang="ts">
import { inject } from 'vue'

// The application shell already names the page in its breadcrumb. Embedded pages
// (and standalone previews) keep a visible heading when rendered without it.
const target = inject<string>('teacherTopbar', '')
defineProps<{ title: string; note?: string; loading?: boolean }>()
</script>

<template>
  <h1 :class="{ 'context-heading': target }">{{ title }}</h1>
  <Teleport defer v-if="note" :to="target || 'body'" :disabled="!target">
    <span :class="target ? 'context-note' : 'local-note'" :title="note" aria-live="polite">
      {{ loading ? '正在加载…' : note }}
    </span>
  </Teleport>
</template>

<style scoped>
h1 { margin: 0; font-size: 20px; }
.context-heading {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}
.context-note, .local-note { color: var(--muted); font-size: 13px; font-weight: 400; }
.context-note {
  border-left: 1px solid var(--line);
  padding-left: 16px;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
@media (max-width: 700px) { .context-note { display: none; } }
</style>
