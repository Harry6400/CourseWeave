<script setup lang="ts">
import { ref, useId } from 'vue'

defineProps<{ title:string; hints:(string|undefined)[] }>()
const emit=defineEmits<{ choose:[index:number] }>()
const board=ref<HTMLElement>()
const id=useId()
const notes=[
  { title:'安排课次',stage:'课前准备',ink:'M3 34 C15 34 16 12 23 12 S34 36 44 36 S57 11 66 11 S78 25 91 19',dot:'M20 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M63 11a3 3 0 1 0 6 0a3 3 0 1 0 -6 0' },
  { title:'从课件构图',stage:'AI 备课',ink:'M4 30 L19 28 L29 7 L39 38 L48 17 L56 28 H89',dot:'M64 14h19v3H64z M64 20h13v3H64z' },
  { title:'探索知识球',stage:'课堂展示',ink:'M4 38 H30 V24 H58 V9 H91',dot:'M13 30h11v3H13z M41 16h11v3H41z M72 18l4 4 7-8 2 2-9 10-6-6z' },
  { title:'发起课堂练习',stage:'当堂反馈',ink:'M8 12 C40 12 50 36 86 36 M8 34 C40 34 50 10 86 10',dot:'M83 10a4 4 0 1 0 8 0a4 4 0 1 0 -8 0 M83 32h8v8H83z' },
  { title:'AI 组卷',stage:'课后练习',ink:'M14 30 A17 17 0 1 1 17 34 L12 40 M14 30 L23 32 M42 22 H90 M25 13 V22 L31 25',dot:'M55 19h4v6h-4z M69 19h4v6h-4z M83 19h4v6h-4z' },
  { title:'接入 WorkBuddy',stage:'外部助手',ink:'M3 30 C34 -29 59 77 92 15 M3 15 C34 73 59 -30 92 30 M82 16 L92 15 L91 25 M4 20 L3 30 L13 29',dot:'' },
  { title:'分析学生学情',stage:'AI 学习建议',ink:'M4 32 L28 18 L52 28 L72 4 L92 17',dot:'M25 26h6v14h-6z M49 35h6v5h-6z M69 15h6v25h-6z M89 25h6v15h-6z' },
]

function focusNote(index:number){
  const buttons=board.value?.querySelectorAll('button')
  buttons?.[Math.max(0,Math.min(index,buttons.length-1))]?.focus()
}
defineExpose({focusNote})
</script>

<template>
  <section ref="board" class="slips" aria-label="选择课堂活动">
    <h2>{{title || '课堂活动便签'}}</h2>
    <div class="papers">
      <div v-for="(note,i) in notes" :key="note.title" class="activity">
        <button type="button" :aria-label="note.title" :aria-describedby="hints[i]?id+'-'+i:undefined"
          @click="emit('choose',i)" @keydown.left.prevent="focusNote(i-1)" @keydown.right.prevent="focusNote(i+1)"
          @keydown.home.prevent="focusNote(0)" @keydown.end.prevent="focusNote(notes.length-1)">
          <span class="phase">{{note.stage}}</span>
          <svg viewBox="0 0 96 46" aria-hidden="true">
            <path :d="note.ink" pathLength="1" stroke="currentColor" stroke-linejoin="round" stroke-linecap="round" stroke-width="2.6" fill="none"/>
            <path v-if="note.dot" :d="note.dot" fill="currentColor"/>
          </svg>
          <strong>{{note.title}}</strong>
          <small v-if="hints[i]" :id="id+'-'+i">{{hints[i]}}</small>
        </button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.slips{
  border:1px solid #e6e4d8;border-radius:12px;clear:both;container-type:inline-size;color:#233f37;
  background:radial-gradient(#90978145 .8px,transparent .9px) 0 0/17px 17px,#faf9f3;
  padding:clamp(16px,2vw,28px) clamp(12px,2.6vw,40px) clamp(30px,4vw,58px)
}
.slips h2{
  margin:0 auto 1.15em;max-width:1090px;overflow-wrap:anywhere;
  font:600 clamp(20px,2.3cqw,28px)/1.4 "Source Han Serif SC","Songti SC",SimSun,serif
}
.papers{
  display:grid;grid-template-columns:repeat(8,minmax(0,1fr));align-items:stretch;
  gap:clamp(30px,3.3cqw,42px) 2.5%;margin:auto;max-width:1090px
}
.activity{grid-column:span 2;display:flex;min-width:0;--sheet:#ffebac;--turn:-3deg;--ink:#704813;--lift:0px}
.activity:nth-child(2){--sheet:#c7ebe3;--turn:2deg;--ink:#1d6056;--lift:8px}
.activity:nth-child(3){--sheet:#ffdac7;--turn:-1.3deg;--ink:#863f29;--lift:-5px}
.activity:nth-child(4){--sheet:#d8e7fa;--turn:3deg;--ink:#325784;--lift:4px}
.activity:nth-child(5){grid-column:2/span 2;--sheet:#e6def7;--turn:1.6deg;--ink:#544276}
.activity:nth-child(6){--sheet:#ffe0b5;--turn:-2.8deg;--ink:#75431f;--lift:6px}
.activity:nth-child(7){--sheet:#c6e9ed;--turn:1.8deg;--ink:#215a66;--lift:-3px}
.activity button{
  position:relative;top:var(--lift);width:100%;min-height:clamp(146px,16cqw,184px);padding:18px clamp(13px,1.6cqw,21px) 22px;
  display:flex;flex-direction:column;align-items:flex-start;gap:5px;cursor:pointer;border:0;
  background:linear-gradient(156deg,#fff4,transparent 54%,#432d0606),var(--sheet);
  text-align:left;text-wrap:balance;font:inherit;color:#203632;overflow-wrap:anywhere;
  transform:rotate(var(--turn));transform-origin:50% 10%;box-shadow:0 1px 2px #42371414,2px 8px 10px -4px #493f2929
}
.activity button::before{
  content:"";position:absolute;top:-9px;left:34%;width:32%;height:18px;transform:rotate(-4deg);
  background:repeating-linear-gradient(90deg,#fff1 0 2px,transparent 2px 4px),#e2dcc6b5;
  clip-path:polygon(0 0,100% 0,97% 20%,100% 35%,98% 57%,100% 83%,98% 100%,0 100%,2% 77%,0 53%,2% 31%)
}
.activity:nth-child(even) button::before{transform:rotate(5deg)}
.activity button::after{
  content:"";position:absolute;inset:auto 0 0 auto;width:19px;height:19px;
  background:linear-gradient(135deg,#45301819,#fff7 48%,#44370b14 51%,#faf9f3 60%);
  box-shadow:-2px -2px 4px -2px #38260a21
}
.phase,.activity small{color:var(--ink);font-size:13px;line-height:1.45}
.activity svg{height:clamp(33px,4cqw,48px);align-self:flex-end;color:var(--ink);margin:auto 0 3px}
.activity strong{font-size:clamp(16px,1.82cqw,20px);line-height:1.45;font-weight:600}
.activity small{display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:2;overflow:hidden}
.activity:focus-within,.activity:hover{z-index:1}
.activity button:focus-visible{outline:3px solid #245948;outline-offset:4px}
.activity button:active{box-shadow:0 2px 4px #4533182b}
@media(prefers-reduced-motion:no-preference){
  .activity button{transition:transform .22s ease-out,box-shadow .22s ease-out}
  .activity button:is(:hover,:focus-visible){transform:translateY(-5px);box-shadow:1px 13px 17px -5px #46371638}
  .activity button:active{transform:translateY(1px) scale(.99)}
  .activity button:is(:hover,:focus-visible) path:first-child{stroke-dasharray:1;animation:ink .48s ease-out}
  @keyframes ink{from{stroke-dashoffset:1}to{stroke-dashoffset:0}}
}
@container (max-width:780px){
  .papers{grid-template-columns:repeat(4,minmax(0,1fr));column-gap:5%;row-gap:26px}
  .activity:nth-child(5){grid-column:span 2}
  .activity:nth-child(7){grid-column:2/span 2}
  .activity button{min-height:140px;padding:14px 11px 18px;top:0;transform:rotate(calc(var(--turn)*.6))}
  .activity strong{font-size:15px}
}
@container (max-width:310px){
  .papers{display:flex;flex-direction:column}
  .activity button{min-height:112px;padding-inline:18px}
}
</style>
