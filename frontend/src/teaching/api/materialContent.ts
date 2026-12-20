import request from '../../api/request'

export interface MaterialContent {
  url: string
  dispose: () => void
}

export function isManagedContent(url?: string | null): url is string {
  return !!url && /^\/api\/resources\/v1\/editions\/[1-9]\d{0,18}\/content$/.test(url)
}

const invalid = () => new Error('原件不可用，请刷新资源页面并重新核对班级范围')
const inline = /^(text\/plain|image\/(png|jpeg|gif|webp)|application\/pdf|video\/(webm|mp4|ogg|quicktime))$/i

async function readBlob(url: string, download: boolean): Promise<MaterialContent> {
  const response = await request.get<Blob>(url, {
    responseType: 'blob',
    params: { download },
    timeout: 180_000,
    skipGlobalErrorMessage: true,
  })
  const raw = response.data
  if (!(raw instanceof Blob) || !raw.size) throw invalid()
  if (download) {
    // A download must never produce an executable object URL in the app's origin.
    if (raw.type.split(';')[0] !== 'application/octet-stream') throw invalid()
  } else if (!inline.test(raw.type.split(';')[0] || '')) throw invalid()
  const href = URL.createObjectURL(raw)
  return { url: href, dispose: () => URL.revokeObjectURL(href) }
}

/** Native media element requests cannot set Authorization. Use a short session-bound
 * preview path on the normal same-origin proxy, and an authenticated Blob elsewhere. */
export async function openMaterial(
  url: string,
  mode: 'preview' | 'download' = 'preview',
): Promise<MaterialContent> {
  if (!isManagedContent(url)) throw invalid()
  if (mode === 'download') return readBlob(url, true)
  const api = import.meta.env.VITE_API_BASE_URL
  if (api && new URL(api, window.location.href).origin !== window.location.origin) {
    return readBlob(url, false)
  }
  const endpoint = url + '/preview'
  const { data } = await request.post<unknown, { data: { id: string } }>(endpoint)
  if (!data || !/^[a-f0-9]{32}$/.test(data.id)) throw invalid()
  const path = endpoint + '/' + data.id
  let live = true
  return {
    url: (api || '').replace(/\/$/, '') + path,
    dispose() {
      if (!live) return
      live = false
      // The server also expires unused sessions if the tab or connection closes.
      void request.delete(path, { skipGlobalErrorMessage: true }).catch(() => {})
    },
  }
}
