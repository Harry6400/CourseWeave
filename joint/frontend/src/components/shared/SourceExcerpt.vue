<script setup lang="ts">
import { computed } from 'vue'
import { Document } from '@element-plus/icons-vue'
const props=defineProps<{ label?: string; text?: string; term?:string }>()
const parts=computed(()=>props.term ? props.text?.split(props.term) : [props.text])
// The server returns a bounded passage. Keep it verbatim, including partial words.
const openEnd=computed(()=>props.text && props.text.length>=92 && !/[。？！…!?.”」)）]$/.test(props.text.trimEnd()))
</script>

<template>
  <blockquote v-if="text" class="source-excerpt">
    <cite><el-icon aria-hidden="true"><Document /></el-icon>{{ label || '课件摘录' }}</cite>
    <span><template v-for="(part,i) in parts" :key="i"><mark v-if="i">{{term}}</mark>{{part}}</template><i v-if="openEnd" title="摘录至此">…</i></span>
  </blockquote>
</template>

<style scoped>
.source-excerpt { display:grid;gap:6px;margin:4px 0;color:#435667;font-size:14px;line-height:1.75;overflow-wrap:anywhere }
.source-excerpt span{white-space:pre-wrap}
cite{display:flex;align-items:center;gap:6px;font-size:13px;font-style:normal;font-weight:600;line-height:1.5;color:#126f66}
cite .el-icon{flex:none;font-size:15px}
mark{background:#dcf4ee;color:#105d55;border-radius:3px;padding-inline:1px}
</style>
