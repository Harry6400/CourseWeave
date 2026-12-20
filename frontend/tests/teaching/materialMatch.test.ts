import { it, expect, vi } from 'vitest'
import { extractResourceKnowledge } from '../../src/teaching/api/ai'
import request from '../../src/api/request'
vi.mock('../../src/api/request',()=>({default:{post:vi.fn()}}))
it('passes only the resource id and edition guards',()=>{
  extractResourceKnowledge(9,2,0)
  expect(request.post).toHaveBeenCalledWith('/api/ai/knowledge-extract',{resourceId:9},{params:{courseId:2,version:0}})
})
