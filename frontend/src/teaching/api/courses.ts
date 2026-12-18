import request from '../../api/request'

export interface AiCourseCatalogDraftNode {
  title: string
  nodeType: '章' | '节'
  code: string
  parentCode?: string | null
  knowledgePoints: string[]
}

export interface AiCourseCatalogDraft {
  nodes: AiCourseCatalogDraftNode[]
}

export function generateCourseCatalogDraft(courseId: number, file: File) {
  const formData = new FormData()
  formData.append('courseId', String(courseId))
  formData.append('file', file)

  return request.post<any, { code: number; data: AiCourseCatalogDraft }>(
    '/api/ai/course-catalog-draft',
    formData,
    {
      headers: {
        'Content-Type': 'multipart/form-data',
      },
      timeout: 210000,
      skipGlobalErrorMessage: true,
    },
  )
}
