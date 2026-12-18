// Public surface for the shared profile and the optional assessment module.
export { getClasses, getClassDetail, getClassStudents, type TeachingClass, type ClassStudent } from './api/classes'
export { getTeacherStudents, type TeacherStudent } from './api/teacherStudents'
export { getResources, createResource, uploadFile, type CourseResource } from './api/resources'
export { getKnowledgeGraph } from './api/knowledge'
