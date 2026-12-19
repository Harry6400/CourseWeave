<script setup lang="ts">
import { inject, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { edgeCurve, placeNodes, readPositions, type GraphEdge, type GraphNode, type Positions } from '../graphModel'

const props = defineProps<{
  nodes: GraphNode[]
  visible: GraphNode[]
  edges: GraphEdge[]
  storageKey: string
}>()
const emit = defineEmits<{ select: [id: string] }>()
const toast = inject<(message: string) => void>('showTeacherToast')
const canvas = ref<HTMLDivElement>()
let chart: echarts.ECharts | undefined
let resize: ResizeObserver | undefined
let saved: Positions = {}
let dragged = ''
let width = 0
let height = 0
const palette = ['#137e76', '#385db7', '#86570d', '#7042b8', '#a04263', '#236583']

const escapeHtml = (value: string) => value
  .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
  .replaceAll('"', '&quot;').replaceAll("'", '&#039;')

function tooltip(node: GraphNode) {
  return `<div style="max-width:min(280px,60vw);white-space:normal;overflow-wrap:anywhere;line-height:1.6;color:#334155;">
    <strong style="color:#14213d;font-size:15px">${escapeHtml(node.name)}</strong>
    <div>第 ${node.level} 层 · ${escapeHtml(node.difficulty)} · ${node.resourceCount} 项资源</div>
    <div>${escapeHtml(node.description.slice(0, 120))}${node.description.length > 120 ? '…' : ''}</div>
    <div style="color:#12665e">前置知识 · ${escapeHtml(node.prerequisites.join('、') || '无')}</div>
  </div>`
}

function draw() {
  if (!chart || !canvas.value?.clientWidth || !props.visible.length) return
  chart.resize()
  const compact = chart.getWidth() < 460 || props.nodes.length > 24
  const pad = compact ? 34 : 46
  width = Math.max(1, chart.getWidth() - pad * 2)
  height = Math.max(1, chart.getHeight() - pad * 2)
  const layout = placeNodes(props.nodes, saved, width < height)
  const nodesById = new Map(props.visible.map(node => [node.id, node]))
  const size = Math.max(44, Math.min(compact ? 64 : 86, Math.sqrt(width * height / props.nodes.length) * .48))
  const nodes = props.visible.map(node => ({
    id: node.id, name: node.name, draggable: true,
    x: layout[node.id]!.x * width, y: layout[node.id]!.y * height,
    itemStyle: { color: palette[(node.level - 1) % palette.length], borderColor: '#fff', borderWidth: 3 },
    symbolSize: size,
    label: {
      show: true, color: '#fff', fontSize: size > 60 ? 13 : 11, fontWeight: 600,
      width: size * .78, lineHeight: 16, overflow: 'breakAll', height: size * .64, lineOverflow: 'truncate',
    },
  }))
  const pixels = new Map(nodes.map(node => [node.id, node]))
  // ECharts fits the data extent on each update. Fixed boundaries keep a single node
  // draggable and preserve positions when searching or removing a boundary node.
  const bounds = [0, 1].map(i => ({
    id: 'bound-' + i, name: '', x: i * width, y: i * height, symbol: 'none', symbolSize: 0,
    label: { show: false }, tooltip: { show: false }, silent: true,
  }))
  chart.setOption({
    animation: false,
    tooltip: {
      trigger: 'item', confine: true, backgroundColor: '#fff', borderColor: '#dce7f1',
      formatter: (params: { data: { id: string; relation?: string } }) => {
        const node = nodesById.get(params.data.id)
        return node ? tooltip(node) : escapeHtml(params.data.relation ?? '')
      },
    },
    series: [{
      id: 'knowledge', type: 'graph', layout: 'none', data: [...nodes, ...bounds],
      left: pad, right: pad, top: pad, bottom: pad, roam: true, scaleLimit: { min: 0.45, max: 3.5 },
      links: props.edges.map(edge => ({
        source: edge.source, target: edge.target, relation: edge.relation,
        lineStyle: { curveness: edgeCurve(pixels.get(edge.source)!, pixels.get(edge.target)!, nodes, size, width, height) },
        symbol: ['none', edge.relationType === 'RELATED' ? 'none' : 'arrow'],
        label: { show: !compact && props.edges.length <= 28, formatter: edge.relation, color: '#455970',
          backgroundColor: '#f8fafc', padding: [2, 5], fontSize: 11 },
      })),
      edgeSymbolSize: [0, 8], autoCurveness: true,
      lineStyle: { color: '#91a6bf', width: 1.7, opacity: .92 },
      emphasis: { focus: 'adjacency', scale: 1.06, lineStyle: { color: '#167f73', width: 3, opacity: 1 } },
    }],
  }, true)
}

function storeLayout() {
  if (!props.storageKey) return
  try {
    if (Object.keys(saved).length) localStorage.setItem(props.storageKey, JSON.stringify(saved))
    else localStorage.removeItem(props.storageKey)
  } catch {
    toast?.('浏览器无法保存布局，刷新后将恢复默认位置')
  }
}

function zoom(factor: number) {
  if (!chart) return
  chart.dispatchAction({
    type: 'graphRoam', seriesId: 'knowledge', zoom: factor,
    originX: chart.getWidth() / 2, originY: chart.getHeight() / 2,
  })
}

function reset() {
  saved = {}
  storeLayout()
  draw()
}

defineExpose({ zoom, reset, fit: draw })

watch(() => [props.nodes, props.visible, props.edges, props.storageKey], () => {
  saved = readPositions(props.storageKey)
  draw()
}, { flush: 'post' })

onMounted(() => {
  if (!canvas.value) return
  saved = readPositions(props.storageKey)
  chart = echarts.init(canvas.value)
  chart.on('click', params => {
    if (params.dataType === 'node') {
      chart?.dispatchAction({ type: 'hideTip' })
      emit('select', (params.data as { id: string }).id)
    }
  })
  chart.on('mousedown', params => {
    dragged = params.dataType === 'node' ? (params.data as { id: string }).id : ''
  })
  chart.getZr().on('dragend', event => {
    const id = dragged
    dragged = ''
    if (!chart || !event.target || !id || !props.visible.some(node => node.id === id)) return
    // The draggable path lives inside a transformed graph symbol. Use its centre
    // in chart coordinates so an off-centre grab, pan or zoom does not move the saved point.
    const [x, y] = chart.convertFromPixel({ seriesIndex: 0 }, event.target.transformCoordToGlobal(0, 0))
    if (x == null || y == null) return
    if (!Number.isFinite(x) || !Number.isFinite(y)) return
    const previous = placeNodes(props.nodes, saved, width < height)[id]!
    if (Math.hypot(previous.x * width - x, previous.y * height - y) < 2) return
    const position = { x: Math.max(0, Math.min(1, x / width)), y: Math.max(0, Math.min(1, y / height)) }
    saved[id] = position
    storeLayout()
    if (x < 0 || x > width || y < 0 || y > height) draw()
  })
  resize = new ResizeObserver(draw)
  resize.observe(canvas.value)
  draw()
})
onBeforeUnmount(() => {
  resize?.disconnect()
  chart?.dispose()
})
</script>

<template>
  <div ref="canvas" role="img" aria-label="知识图谱，切到列表也可逐项查看和编辑"></div>
</template>
