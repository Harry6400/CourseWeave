<script setup lang="ts">
defineProps<{speaking?: boolean}>()
</script>
<template>
  <svg viewBox="0 0 104 102" width="92" aria-label="数字助教">
    <circle cx="50" cy="52" r="46" fill="#d8eee9"/>
    <path d="M27 92Q29 63 53 65T78 92Q54 105 27 92" fill="#1a857c"/>
    <rect x="15" y="20" width="73" height="53" rx="20" fill="#fff" stroke="#20515c" stroke-width="3"/>
    <path d="M51 19V11" stroke="#20515c" stroke-width="3"/><circle cx="51" cy="8" r="5" fill="#faa951"/>
    <rect x="24" y="29" width="55" height="35" rx="13" fill="#173f50"/>
    <g fill="#a8ede1"><circle cx="39" cy="43" r="4"/><circle cx="64" cy="43" r="4"/></g>
    <path v-if="!speaking" d="M45 52Q51 58 57 52" stroke="#fff" fill="none" stroke-width="2.5" stroke-linecap="round"/>
    <ellipse v-else cx="51" cy="54" rx="6" ry="4" fill="#fff"/>
    <path d="M44 80L39 84L44 88M58 80L63 84L58 88M53 78L49 90" fill="none" stroke="white" stroke-width="2"/>
  </svg>
</template>
