import { inject, watchEffect, type InjectionKey, type ShallowRef } from 'vue'
import type { RouteLocationRaw } from 'vue-router'

/** Only the mounted view knows which course and room have actually loaded. */
export type TeachingContext = {
  courseId: number
  python: boolean
  classId?: number
  catalogNodeId?: number
  date?: string
  time?: string
}
export const contextKey: InjectionKey<ShallowRef<TeachingContext | undefined>> = Symbol('teachingContext')

export function useTeachingContext(read: () => TeachingContext | undefined) {
  const active = inject(contextKey, undefined)
  if (!active) return
  watchEffect(onCleanup => {
    const value = read()
    if (!value) return
    active.value = value
    onCleanup(() => { if (active.value === value) active.value = undefined })
  }, { flush: 'sync' })
}

export function teachingDestination(path: string, state?: TeachingContext, previous?: TeachingContext): RouteLocationRaw {
  if (!state) return path
  const { courseId, classId, python, catalogNodeId } = state
  switch (path) {
    case '/teacher/workbench': {
      const same = classId && previous?.classId === classId && previous.courseId === courseId
      return { path, query: {
        view: 'schedule', courseId, classId: python ? classId : undefined, lessonClass: python ? undefined : classId,
        catalogNodeId: catalogNodeId ?? (same ? previous.catalogNodeId : undefined),
        date: same ? previous.date : undefined,
        time: same && (!catalogNodeId || previous.catalogNodeId === catalogNodeId) ? previous.time : undefined,
      } }
    }
    case '/teacher/assistant':
    case '/teacher/courses': return { path, query: { courseId, classId } }
    case '/teacher/compare': return { path, query: { courseId, classId, catalogNodeId } }
    case '/teacher/knowledge-graph': return { path, query: python ? { courseId, classId } : { courseId, lessonClass: classId } }
    case '/teacher/resources': return { path, query: { courseId, classId } }
    case '/teacher/students': return classId ? { path, query: { classId } } : path
    case '/teacher/studio':
    case '/teacher/radar':
    case '/teacher/planner':
    case '/teacher/ask': return python && classId ? { path, query: { classId } } : path
    default: return path
  }
}
