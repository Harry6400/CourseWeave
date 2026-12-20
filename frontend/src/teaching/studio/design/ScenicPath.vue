<script setup lang="ts">
import { computed, useId } from 'vue'
import { View, ChatLineRound, Monitor, Search, Finished } from '@element-plus/icons-vue'
import type { lessonRoutes } from './walkthrough'
const props = defineProps<{ routes: ReturnType<typeof lessonRoutes>; branch: number; step: number }>()
const emit = defineEmits<{ select: [branch: number, step: number] }>()
const uid = useId()
const pins = computed(() => [
  { branch: 0, step: 0, x: 15, y: 26, icon: View },
  { branch: 0, step: 1, x: 46, y: 26, icon: ChatLineRound },
  { branch: 1, step: 0, x: 15, y: 69, icon: Monitor },
  { branch: 1, step: 1, x: 46, y: 69, icon: Search },
  { branch: props.branch, step: 2, x: 83, y: 47, icon: Finished },
].map(p => ({...p, ...props.routes[p.branch].steps[p.step]})))
const routesD = ['M15 26 C26 21 35 18 46 26 S65 42 83 47','M15 69 C24 76 34 73 46 69 S65 52 83 47']
</script>
<template>
  <div class="scenery" role="group" aria-label="两种讲法的时间分配">
    <svg class="land" viewBox="0 0 900 240" preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <linearGradient :id="uid" x2="0" y2="1">
          <stop stop-color="#86c7ab"/><stop offset="1" stop-color="#d9f0e6" stop-opacity=".12"/>
        </linearGradient>
      </defs>
      <circle cx="658" cy="54" r="31" fill="#f2cb81" opacity=".52"/>
      <path d="M0 98 47 53 88 72 153 34 208 80 231 73 292 109 336 78 392 95 498 47 523 66 584 24 691 103 751 61 792 77 848 19 900 40V240H0Z"
        :fill="'url(#'+uid+')'" opacity=".55"/>
      <path d="M0 58 41 100 86 96 123 121 148 111 218 143 308 91 340 101 383 79 438 129 468 119 509 145 637 74 684 123 759 88 812 104 900 44V240H0Z"
        :fill="'url(#'+uid+')'" opacity=".75"/>
      <g fill="none" stroke="#317c68" stroke-linecap="round">
        <path d="M591 43q7-4 13 3 4-8 12-8m-66 24q6-2 9 3 5-6 10-4m52-33q7-3 11 2 3-5 7-6" stroke-width="1.5"/>
        <path v-for="i in 11" :key="i" :transform="'translate(0 '+(i*4)+')'" opacity=".15"
          d="M-15 110 Q77 127 122 148 T277 156 T461 161 T670 151 T943 92"/>
      </g>
      <path d="M0 145q89-17 149 35t216 57H0ZM900 107q-17 5-43 38t-70 29q-73 12-108 34l-133 32h354Z" fill="#86bfaa" opacity=".53"/>
      <path d="M900 125q-46 61-147 68t-125 47h272ZM0 170q64-28 122 17t101 53H0Z" fill="#367c67" opacity=".38"/>
      <g fill="#256754" opacity=".8">
        <path d="M518 209q20 4 44-2l-8 6h-28Z M539 207v-24q9 7 10 20l-10 4m-2-18-9 15h9Z"/>
        <path v-for="i in 12" :key="i" :transform="'translate(' + (831+i*6) + ' ' + (186-i*2.5) + ') scale(' + (0.6 + i%4*0.24) + ')'" d="M0 0v-10l-6 2 5-8-3 1 4-12 4 12-3-1 5 8-5-2V0Z"/>
      </g>
      <path d="M498 216h50m-12 5h40m-90 4h35m76-19h30" stroke="#388b76" opacity=".46"/>
    </svg>
    <svg class="roads" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
      <path v-for="(d,i) in routesD" :key="d" :d="d" :class="{ active: branch===i }"/>
      <path :key="branch" :d="routesD[branch]" class="motion" />
    </svg>
    <button v-for="p in pins" :key="p.name" type="button" :style="{ left:p.x+'%',top:p.y+'%' }"
      :aria-pressed="branch===p.branch && step===p.step" :class="{ on:branch===p.branch, last:p.step===2 }"
      @click="emit('select', p.branch, p.step)">
      <el-icon><component :is="p.icon"/></el-icon>
      <span>{{ p.name }} <b>{{ p.minutes }} 分</b></span>
    </button>
  </div>
</template>
<style scoped>
.scenery{height:212px;position:relative;border-block:1px solid #d7e8dc;background:linear-gradient(#f7fbf6,#e4f4eb 68%,#eef7f2);container-type:inline-size;isolation:isolate}
.land,.roads{position:absolute;inset:0;width:100%;height:100%;z-index:-1}
.roads path{fill:none;stroke:#486fd0;stroke-width:2;stroke-dasharray:4 6;vector-effect:non-scaling-stroke}
.roads .active{stroke:var(--blue);stroke-width:3;stroke-dasharray:none}
.roads .motion{stroke:#b0f3ca;stroke-dasharray:10 108;stroke-linecap:round}
@media(prefers-reduced-motion:no-preference){.motion{animation:current 4s linear infinite}}
@keyframes current{to{stroke-dashoffset:-236}}
.scenery button{position:absolute;transform:translate(-50%,-50%);cursor:pointer;background:none;border:0;padding:0;font:inherit;color:var(--blue)}
button .el-icon{height:39px;width:39px;font-size:20px;display:grid;place-items:center;border-radius:50%;border:2px solid #849fdf;background:#fff;box-shadow:0 3px 10px #16553b18}
.on .el-icon{border-color:var(--blue);color:var(--blue-dark)}
button[aria-pressed=true] .el-icon,button:hover .el-icon{color:white;background:var(--blue-dark);box-shadow:0 0 0 5px #0d745724,0 4px 12px #083a2b26}
button.last .el-icon{border-radius:14px;background:var(--blue-dark);color:#d0f6d6;transform:rotate(6deg)}
button span{position:absolute;top:calc(100% + 6px);left:50%;transform:translateX(-50%);font-size:13px;line-height:20px;white-space:nowrap;border-radius:6px;padding:1px 6px;background:#fffffff2}
.on span{font-weight:650;color:var(--blue-dark)}
b{color:#8d5b1c;font-weight:600}
@container(max-width:455px){button span{font-size:11px}button b{display:block;line-height:13px}button .el-icon{width:32px;height:32px;font-size:17px}}
</style>
