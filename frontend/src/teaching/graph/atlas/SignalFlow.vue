<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import type { Signal } from './signals'
import { at } from './routes'
import type { Camera } from './useMeshViewport'

const props = defineProps<{ width: number; height: number; paths: Signal[]; dark: boolean; camera: Camera }>()
const canvas = ref<HTMLCanvasElement>()
let ctx: CanvasRenderingContext2D | null = null
let observer: IntersectionObserver | undefined
let frame = 0
let previous = -Infinity
let visible = true

function draw(c: CanvasRenderingContext2D, signal: Signal, seconds: number) {
  const { curve, duration, reverse, hot, period, offset, incoming } = signal
  const elapsed = (seconds + offset) % period
  if (elapsed > duration + 0.32) return
  const progress = elapsed / duration
  const point = (t: number) => at(curve, reverse ? 1 - t : t)
  const head = point(Math.min(progress, 1))
  const color = props.dark ? incoming ? '#a7ccff' : hot ? '#60ffd2' : '#5fffe2'
    : incoming ? '#6857e0' : '#008374'
  c.strokeStyle = c.fillStyle = color
  if (progress >= 1) {
    const phase = (elapsed - duration) / 0.32
    c.globalAlpha = (1 - phase) * (hot ? 0.86 : 0.52)
    c.lineWidth = 1
    c.beginPath()
    c.arc(head.x, head.y, 5 + 10 * phase, 0, 2 * Math.PI)
    c.stroke()
    return
  }
  const trail = Math.min(progress, 0.46, 35 / curve.span)
  let last = head
  for (let i = 1; i <= 7; i++) {
    const p = point(progress - trail * i / 7)
    c.globalAlpha = (1 - i / 8) * (hot ? 0.96 : 0.75)
    c.lineWidth = (hot ? 2.85 : 2.25) - i * 0.19
    c.beginPath()
    c.moveTo(last.x, last.y)
    c.lineTo(p.x, p.y)
    c.stroke()
    last = p
  }
  const radius = hot ? 2.4 : 1.9
  for (let i = 3; i > 0; i--) {
    c.globalAlpha = i === 1 ? 1 : i === 2 ? 0.24 : 0.1
    if (i === 1 && props.dark) c.fillStyle = '#edfffa'
    c.beginPath()
    c.arc(head.x, head.y, radius * i, 0, 2 * Math.PI)
    c.fill()
  }
}

// Keep the frame loop off Vue's reactive render path. Pausing unmounts this transparent layer.
function paint(time: number) {
  if (!ctx || !visible || !props.paths.length) return
  frame = requestAnimationFrame(paint)
  if (time - previous < 30) return
  previous = time
  ctx.clearRect(0, 0, props.width, props.height)
  const { x, y, scale } = props.camera
  ctx.save()
  ctx.translate(x, y)
  ctx.scale(scale, scale)
  for (const signal of props.paths) draw(ctx, signal, time / 1000)
  ctx.restore()
}
function resize() {
  if (!canvas.value || !ctx) return
  const ratio = Math.min(2, window.devicePixelRatio || 1, 8192 / Math.max(props.width, props.height))
  canvas.value.width = Math.ceil(props.width * ratio)
  canvas.value.height = Math.ceil(props.height * ratio)
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0)
  ctx.lineCap = 'round'
}
function start() {
  cancelAnimationFrame(frame)
  if (visible && ctx) frame = requestAnimationFrame(paint)
}
onMounted(() => {
  if (!canvas.value || typeof CanvasRenderingContext2D === 'undefined') return
  ctx = canvas.value.getContext('2d')
  resize()
  if (typeof IntersectionObserver !== 'undefined') {
    observer = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting
      start()
    })
    observer.observe(canvas.value)
  }
  start()
})
watch([() => props.width, () => props.height], resize)
onBeforeUnmount(() => {
  observer?.disconnect()
  cancelAnimationFrame(frame)
  ctx = null
})
</script>
<template>
  <canvas ref="canvas" aria-hidden="true" :style="{width: width + 'px', height: height + 'px'}" />
</template>
<style scoped>
canvas { position: absolute; inset: 0; pointer-events: none; }
</style>
