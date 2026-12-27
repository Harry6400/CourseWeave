import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, ref, shallowRef } from 'vue'
import { contextKey, teachingDestination, useTeachingContext, type TeachingContext } from '../../src/teaching/navigation/context'

const last = { courseId: 12, python: false, classId: 18, catalogNodeId: 23, date: '2026-12-28', time: '16:20' }
const active = { courseId: 12, python: false, classId: 18 }
const path = '/teacher/workbench'
describe('teacher navigation', () => {
  it('restores the lesson only inside its original course, class and chapter', () => {
    expect(teachingDestination(path, active, last)).toEqual({ path, query: {
      view: 'schedule', courseId: 12, lessonClass: 18, catalogNodeId: 23, date: last.date, time: last.time,
    } })
    expect(teachingDestination(path, { ...active, catalogNodeId: 45 }, last))
      .toMatchObject({ query: { catalogNodeId: 45, date: last.date, time: undefined } })
    for (const other of [{ ...active, classId: 21 }, { ...active, courseId: 63 }]) {
      expect(teachingDestination(path, other, last))
        .toMatchObject({ query: { date: undefined, time: undefined, catalogNodeId: undefined } })
    }
  })
  it('keeps class and course distinct and does not inject assessment or Python-only arguments', () => {
    expect(teachingDestination('/teacher/compare', last)).toMatchObject({ query: { courseId: 12, classId: 18, catalogNodeId: 23 } })
    expect(teachingDestination('/teacher/resources', last)).toMatchObject({ query: { courseId: 12, classId: 18 } })
    expect(teachingDestination('/teacher/knowledge-graph', active)).toMatchObject({ query: { courseId: 12, lessonClass: 18 } })
    for (const name of ['studio','radar','ask','planner']) {
      const route = '/teacher/' + name
      expect(teachingDestination(route, active)).toBe(route)
      expect(teachingDestination(route, { ...active, python: true })).toEqual({ path: route, query: { classId: 18 } })
    }
    expect(teachingDestination('/teacher/tasks', active)).toBe('/teacher/tasks')
    expect(teachingDestination(path)).toBe(path)
  })
  it('resets on invalidation without an old page clearing a newer page’s context', () => {
    const state = shallowRef<TeachingContext>()
    const valid = ref(true)
    const global = { provide: { [contextKey as symbol]: state } }
    const source = (v: TeachingContext) => mount(defineComponent({
      setup() { useTeachingContext(() => valid.value ? v : undefined); return () => null },
    }), { global })
    const first = source(last)
    const second = source(active)
    first.unmount()
    expect(state.value).toBe(active)
    valid.value = false
    expect(state.value).toBeUndefined()
    valid.value = true
    second.unmount()
    expect(state.value).toBeUndefined()
  })
})
