import { ref, watch } from 'vue'
import { isManagedContent, openMaterial, type MaterialContent } from '../api/materialContent'

export function errorMessage(error: unknown, fallback: string) {
  const cause = error as { code?: string; response?: { status?: number; data?: { message?: string } } }
  if (cause?.response?.data?.message) return cause.response.data.message
  if (cause?.response?.status === 409) return '资料版本已变更，请刷新后重新核对文件和发布范围'
  if (cause?.response?.status === 403) return '当前账号无权执行此操作，请核对资源和班级权限'
  if (cause?.code === 'ECONNABORTED') return '请求超时，请先刷新列表核对保存结果再重试'
  if (cause?.code === 'ERR_NETWORK') return '网络连接失败，请检查连接后重试'
  return (!cause?.response && error instanceof Error && error.message) || fallback
}

export function resolveResourceUrl(url?: string) {
  if (!url) return ''
  const base = (import.meta.env.VITE_API_BASE_URL || window.location.origin).replace(/\/$/, '')
  try {
    const parsed = new URL(url, window.location.origin)
    if (!/^https?:$/.test(parsed.protocol)) return ''
    if (parsed.pathname.startsWith('/uploads/')) return base + parsed.pathname + parsed.search + parsed.hash
    return /^https?:\/\//i.test(url) ? parsed.href : ''
  } catch { return '' }
}

// Each dialog owns its active source. A request that finishes after switching files
// still needs to release its session, without replacing the new preview.
export function useMaterialSource(source: () => string | undefined) {
  const url = ref('')
  const error = ref('')
  const loading = ref(false)
  watch(source, async (raw, _, onCleanup) => {
    let stale = false
    let opened: MaterialContent | undefined
    onCleanup(() => {
      stale = true
      opened?.dispose()
    })
    error.value = ''
    url.value = ''
    loading.value = false
    if (!raw) return
    if (!isManagedContent(raw)) {
      url.value = resolveResourceUrl(raw)
      return
    }
    loading.value = true
    try {
      opened = await openMaterial(raw)
      if (stale) opened.dispose()
      else url.value = opened.url
    } catch (e) {
      if (!stale) error.value = errorMessage(e, '原件预览失败，请关闭后重试')
    } finally {
      if (!stale) loading.value = false
    }
  }, { immediate: true })
  return { url, error, loading }
}

export async function downloadMaterial(raw: string, fileName?: string) {
  const opened = isManagedContent(raw) ? await openMaterial(raw, 'download') : undefined
  try {
    const href = opened?.url ?? resolveResourceUrl(raw)
    if (!href) throw new Error('该资源缺少可访问文件地址')
    const link = document.createElement('a')
    link.href = href
    if (fileName) link.download = fileName
    if (!opened) link.target = '_blank'
    link.rel = 'noopener noreferrer'
    document.body.appendChild(link)
    link.click()
    link.remove()
  } finally {
    if (opened) window.setTimeout(opened.dispose, 30_000)
  }
}
