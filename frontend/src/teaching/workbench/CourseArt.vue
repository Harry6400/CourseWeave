<script setup lang="ts">
import { useGraphMotion } from '../graph/atlas/motion'
const { moving } = useGraphMotion()
</script>
<template>
  <svg class="course-art" :class="{moving}" viewBox="0 0 468 192" fill="none" aria-hidden="true" focusable="false">
    <defs>
      <linearGradient id="cw-screen" x1="0" y1="0" x2="0.95" y2="0.85">
        <stop stop-color="#136a67"/><stop offset="1" stop-color="#0f3f4b"/>
      </linearGradient>
      <linearGradient id="cw-leaf" x1="0" y1="0" x2="1" y2="1">
        <stop stop-color="#82daca"/><stop offset="1" stop-color="#24a698"/>
      </linearGradient>
      <linearGradient id="cw-sheet" x1="0" y1="0" x2="0.8" y2="1">
        <stop stop-color="white"/><stop offset="1" stop-color="#ebfbf7"/>
      </linearGradient>
      <pattern id="cw-net" width="36" height="18" patternUnits="userSpaceOnUse">
        <path d="m0 0 36 18M36 0 0 18" stroke="#499f91" stroke-opacity=".16" stroke-width=".6"/>
      </pattern>
      <filter id="cw-shadow" x="-30%" y="-40%" width="165%" height="190%">
        <feDropShadow dx="1" dy="8" stdDeviation="7" flood-color="#1c766e" flood-opacity=".16"/>
      </filter>
    </defs>
    <path d="M0 88 180 0h288v151l-44 23H177z" fill="url(#cw-net)"/>
    <g stroke="#74bcb3" stroke-width="1.4">
      <path d="m8 124 80-40 144 72 177-87 60 30M31 44l120 60 76-38 173 86" stroke-dasharray="4 5"/>
      <path d="m129 133 86-43 93 46 145-72"/>
    </g>
    <g fill="white" stroke="#6cbeb0" stroke-width="2">
      <circle cx="31" cy="44" r="4"/><circle cx="151" cy="104" r="4"/>
      <circle cx="409" cy="69" r="4"/><circle cx="400" cy="152" r="4"/>
      <circle cx="129" cy="133" r="5"/><circle cx="88" cy="84" r="3"/>
    </g>
    <g filter="url(#cw-shadow)" stroke-linejoin="round">
      <path d="m167 119 102-52 107 53v10l-102 51-107-52z" fill="#379e92"/>
      <path d="m167 119 102-52 107 53-102 51z" fill="url(#cw-leaf)"/>
      <path d="m171 107 100-49 103 51v9l-100 49-103-51z" fill="#afe9da"/>
      <path d="m171 107 100-49 103 51-100 49z" fill="url(#cw-sheet)" stroke="#81cab9"/>
      <path d="m177 94 94-47 97 48-94 47z" fill="#d5f4eb" stroke="#78bdad"/>
      <path d="m180 96 96 47 88-44" stroke="#fff" stroke-width="5"/>
    </g>
    <g transform="matrix(1 .29 0 1 173 11)" filter="url(#cw-shadow)">
      <rect x="6" y="-3" width="124" height="90" rx="9" fill="#6db7af"/>
      <rect width="124" height="90" rx="9" fill="url(#cw-screen)" stroke="#fff" stroke-width="2"/>
      <g fill="#a0e8cf"><circle cx="13" cy="12" r="2.5"/><circle cx="22" cy="12" r="2.5"/></g>
      <circle cx="31" cy="12" r="2.5" fill="#f3c569"/>
      <path d="M6 21h112" stroke="#73c7bd" stroke-opacity=".33"/>
      <g class="code-lines" stroke-width="4" stroke-linecap="round">
        <path d="M14 33h17m22 0h40M27 57h11" stroke="#7ed9c4"/>
        <path d="M39 33h6M27 45h36m-17 12h22M14 69h24" stroke="#f6c573"/>
        <path d="M71 45h28M76 57h14M47 69h31" stroke="#edfaff"/>
      </g>
    </g>
    <g class="chart" transform="matrix(1 -.34 0 1 295 84)" filter="url(#cw-shadow)">
      <rect width="85" height="60" rx="8" fill="url(#cw-sheet)" stroke="#91cec2" stroke-width="1.3"/>
      <path d="M12 48h60" stroke="#aad8d2" stroke-width="2" stroke-linecap="round"/>
      <rect x="16" y="30" width="9" height="13" rx="2" fill="#9fdcd1"/>
      <rect x="30" y="23" width="9" height="20" rx="2" fill="#56c2ac"/>
      <rect x="44" y="28" width="9" height="15" rx="2" fill="#f5bb69"/>
      <rect x="58" y="13" width="9" height="30" rx="2" fill="#138a7c"/>
    </g>
    <g transform="translate(125 75) rotate(-8)" filter="url(#cw-shadow)">
      <rect width="51" height="42" rx="10" fill="white" stroke="#b3ded6"/>
      <path d="m17 15-7 6 7 6m17-12 7 6-7 6m-6-16-6 20" stroke="#0d8a78" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
    </g>
    <g fill="#e8ac43"><path d="M369 12q0 11 10 11-10 0-10 11 0-11-10-11 10 0 10-11"/>
      <circle cx="107" cy="50" r="3.8"/><circle cx="430" cy="119" r="3.5"/></g>
    <path d="M150 23v14m-7-7h14m262 6v10m-5-5h10" stroke="#27a590" stroke-width="2.5" stroke-linecap="round"/>
  </svg>
</template>
<style scoped>
.course-art {
  position:absolute;
  height:100%;
  width:min(43%,530px);
  right:0;
  top:0;
  pointer-events:none;
}
@media (prefers-reduced-motion:no-preference){
  .moving .code-lines path {stroke-dasharray:140;animation:code-in 2.6s ease-out backwards}
  .moving .code-lines path:nth-child(2) {animation-delay:.18s}
  .moving .code-lines path:nth-child(3) {animation-delay:.34s}
  .moving .chart rect[rx="2"]{transform-box:fill-box;transform-origin:bottom;animation:bar-in .8s ease-out backwards .65s}
  .moving .chart rect[rx="2"]:nth-child(even){animation-delay:.83s}
  @keyframes code-in{from{stroke-dashoffset:140}}
  @keyframes bar-in{from{transform:scaleY(0)}}
}
</style>
