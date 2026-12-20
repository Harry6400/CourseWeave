import request from '../../api/request'
import type { TeachingClass } from './classes'
import type { KnowledgeGraphData } from './knowledge'
import type { CourseResource } from './resources'

export type RoomSummary = Pick<TeachingClass, 'id' | 'semester' | 'className' | 'status' | 'studentCount'>
export type RecentMaterial = Pick<CourseResource, 'id' | 'resourceTitle' | 'fileName' | 'createdAt'>

export interface TeachingOverview {
  hasOtherCourses?: boolean
  legacyRooms?: TeachingClass[]
  rooms: RoomSummary[]
  studentCount?: number
  confirmedCount?: number
  graph?: KnowledgeGraphData | null
  resourceCount?: number
  recent?: RecentMaterial[]
  linked: number[]
  partial: boolean
}

export function getOverview() {
  return request.get<unknown, { data: TeachingOverview }>('/api/knowledge/v1/overview')
}

export interface AllCoursesOverview {
  rooms: Array<Pick<RoomSummary, 'id' | 'className' | 'studentCount'> & { courseId: number; courseName: string }>
  studentCount: number
  nodeCount: number
  resourceCount: number
  recent: RecentMaterial[]
}

export function getAllOverview() {
  return request.get<unknown, { data: AllCoursesOverview }>('/api/knowledge/v1/overview/all')
}
