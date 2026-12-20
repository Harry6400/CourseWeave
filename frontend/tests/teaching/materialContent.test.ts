import { afterEach, expect, it, vi } from 'vitest'
import request from '../../src/api/request'
import { isManagedContent, openMaterial } from '../../src/teaching/api/materialContent'

vi.mock('../../src/api/request', () => ({ default: { post: vi.fn(), delete: vi.fn(), get: vi.fn() } }))
const url = '/api/resources/v1/editions/32/content'
const id = 'a'.repeat(32)
afterEach(() => {
  vi.resetAllMocks()
  vi.unstubAllEnvs()
  vi.unstubAllGlobals()
})

it('accepts only the canonical local API and closes a session preview once', async () => {
  for (const candidate of ['https://site.invalid' + url, url + '?id=7', url + '/preview', '/uploads/a', '//site']) {
    expect(isManagedContent(candidate)).toBe(false)
    await expect(openMaterial(candidate)).rejects.toThrow('原件不可用')
  }
  expect(request.post).not.toHaveBeenCalled()
  vi.mocked(request.post).mockResolvedValue({ data: { id } })
  vi.mocked(request.delete).mockResolvedValue({})
  const preview = await openMaterial(url)
  expect(preview.url).toBe(url + '/preview/' + id)
  preview.dispose()
  preview.dispose()
  expect(request.delete).toHaveBeenCalledTimes(1)
  expect(request.delete).toHaveBeenCalledWith(preview.url, { skipGlobalErrorMessage: true })
})

it('never navigates to paths supplied as handles or makes HTML/JSON responses into app URLs', async () => {
  vi.mocked(request.post).mockResolvedValue({ data: { id: '//site.invalid' } })
  await expect(openMaterial(url)).rejects.toThrow()
  vi.mocked(request.get).mockResolvedValue({ data: new Blob(['x'], { type: 'text/html' }) })
  await expect(openMaterial(url, 'download')).rejects.toThrow()
  vi.stubEnv('VITE_API_BASE_URL', 'https://other.invalid')
  await expect(openMaterial(url)).rejects.toThrow()
})

it('downloads authenticated bytes and releases the object URL', async () => {
  const create = vi.fn().mockReturnValue('blob:example')
  const revoke = vi.fn()
  vi.stubGlobal('URL', { createObjectURL: create, revokeObjectURL: revoke })
  vi.mocked(request.get).mockResolvedValue({ data: new Blob(['a'], { type: 'application/octet-stream' }) })
  const content = await openMaterial(url, 'download')
  expect(request.get).toHaveBeenCalledWith(url, expect.objectContaining({ params: { download: true }, responseType: 'blob' }))
  expect(content.url).toBe('blob:example')
  content.dispose()
  expect(revoke).toHaveBeenCalledWith('blob:example')
})
