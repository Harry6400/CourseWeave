<script setup lang="ts">
import PrivateMessages from '../../components/shared/PrivateMessages.vue'
import { getTeachingRoster } from '../../api/teacherStudents'

import { inject, onMounted, onUnmounted, ref } from 'vue'
import { fetchThread, inboxUpdate, readMessage } from './teacherInbox'

const panel = ref<InstanceType<typeof PrivateMessages>>()
const update = inject(inboxUpdate, null)
onMounted(() => {
  if (update) update.value = async items => panel.value?.syncInbox(items, fetchThread, readMessage)
})
onUnmounted(() => {
  if (update) update.value = undefined
})

async function fetchContacts() {
  const students = await getTeachingRoster({})
  const people=new Map<number,{id:number;name:string;detail:string}>()
  for(const {id,name,studentNo,className} of students){
    const group=className?.replace(/^Python\s*数据分析\s*·\s*/, '') || className
    const previous=people.get(id)
    if(previous){
      if(group && !previous.detail.split(' · ').includes(group)) previous.detail+=' · '+group
    }else people.set(id,{
      id,
      name: name || studentNo,
      detail:[studentNo,group].filter(Boolean).join(' · '),
    })
  }
  return [...people.values()]
}
</script>

<template>
  <PrivateMessages ref="panel" title="教师私信" :fetch-contacts="fetchContacts" />
</template>
