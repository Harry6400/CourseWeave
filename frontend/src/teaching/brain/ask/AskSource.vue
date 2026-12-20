<script setup lang="ts">
import { computed } from 'vue'
import type { GraphInsight } from '../../api/graphInsight'
import ConfirmedSources from '../../components/ConfirmedSources.vue'
import { actionRoute } from '../../flow/actionRoute'

const props = defineProps<{ report: GraphInsight; nodeId: number; returnLink?: string }>()
const hasSources = computed(() => props.report.partialMaterials ||
  props.report.nodes.some(n => n.nodeId === props.nodeId && n.quotes > 0))
</script>

<template>
  <ConfirmedSources v-if="hasSources" :report="report" :node-id="nodeId" :return-link="returnLink" />
  <RouterLink v-else :to="actionRoute(report, nodeId, 'resources')">核对本班资料和引文关联</RouterLink>
</template>
