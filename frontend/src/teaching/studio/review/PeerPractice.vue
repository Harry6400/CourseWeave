<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { Observation } from '../lesson'
import type { Team } from './types'
import { createTeam, coveredRoles, roles } from './practice'

const teams = defineModel<Team[]>({ required:true })
const props = defineProps<{ rows: Observation[]; task: string }>()
const emit = defineEmits<{ save: [] }>()
const members = ref<string[]>([])
const names = computed(() => new Set(props.rows.map(row => row.alias.trim())))
const groups = computed(() => teams.value.filter(team => !props.task || team.task===props.task))
watch(() => props.task, () => { members.value = [] })
function add() {
  try {
    teams.value.unshift(createTeam(props.task, members.value, teams.value))
    members.value = []
    emit('save')
  } catch (error) { ElMessage.warning((error as Error).message) }
}
</script>
<template>
  <h2>同伴编程</h2>
  <p class="lead">选择作业与三人后，轮换驾驶员、审阅者和测试者。每人至少解释一次他人的代码，角色覆盖只统计已有证据的轮次。</p>
  <div class="tools">
    <el-select popper-class="teaching-options" :show-arrow="false" v-model="members" filterable multiple allow-create default-first-option :multiple-limit="3"
      aria-label="班内代号" placeholder="输入或选择班内代号" style="max-width:320px">
      <el-option v-for="name in names" :key="name" :value="name"/>
    </el-select>
    <el-button type="primary" :disabled="!task||members.length!==3" @click="add">创建轮换小组</el-button>
    <small role="status">{{ task?'已选 '+members.length+' / 3 人，可输入代号按回车添加':'先在上方选择一份作业' }}</small>
  </div>
  <section v-for="group in groups" :key="JSON.stringify([group.task,group.members])" class="line">
    <div class="tools">
      <b>{{ group.task }}</b>
      <el-radio-group v-model="group.round" size="small" aria-label="轮换">
        <el-radio-button v-for="i in 3" :key="i" :value="i-1">第 {{ i }} 轮</el-radio-button>
      </el-radio-group>
      <el-button @click="emit('save')">保存小组证据</el-button>
      <el-popconfirm title="移除此组及三轮证据？" @confirm="teams.splice(teams.indexOf(group),1);emit('save')">
        <template #reference><el-button link type="danger">移除</el-button></template>
      </el-popconfirm>
    </div>
    <div v-for="(member,i) in group.members" :key="member">
      <p><b>{{ member }} · 本轮{{ roles[(i+group.round)%3] }}</b>　已记录 {{ coveredRoles(group,i).length }} / 3 个角色 · {{ group.explanations[i].trim()?'已解释':'待解释' }}</p>
      <div class="roles">
        <span v-for="role in roles" :key="role" :class="{covered:coveredRoles(group,i).includes(role)}">{{ role }} · {{ coveredRoles(group,i).includes(role)?'已记录':'待记录' }}</span>
      </div>
      <div class="pair">
        <el-input v-model="group.notes[group.round*3+i]" :aria-label="member+'的本轮证据'" placeholder="本轮操作、审阅或测试的证据"/>
        <el-input v-model="group.explanations[i]" :aria-label="member+'的代码解释'" placeholder="三轮共用 · 解释了谁的哪段代码，如何解释？"/>
      </div>
    </div>
  </section>
</template>
<style scoped>
.roles{display:flex;gap:4px 12px;flex-wrap:wrap;margin:4px 0 10px;font-size:13px;color:var(--muted)}
.covered{color:var(--blue);font-weight:600}
</style>
