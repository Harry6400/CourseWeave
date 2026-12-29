<script setup lang="ts">
import PrivateMessages from '../../components/shared/PrivateMessages.vue'
import { getTeachingRoster } from '../../api/teacherStudents'

async function fetchContacts() {
  const students = await getTeachingRoster({})
  return students.map(({ id, name, studentNo, className }) => ({
    id,
    name: name || studentNo,
    detail: [studentNo, className?.replace(/^Python\s*数据分析\s*·\s*/, '') || className].filter(Boolean).join(' · '),
  }))
}
</script>

<template>
  <PrivateMessages title="教师私信" :fetch-contacts="fetchContacts" />
</template>
