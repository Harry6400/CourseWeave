import request from '../../api/request'
import { editions, type Edition } from '../api/editions'
import { retiredEditionIds } from './scope'
import { isManagedContent } from '../api/materialContent'
import { extractLocalGraph } from '../api/knowledge'

export function canBuildFrom(item: Edition) {
  return isManagedContent(item.fileUrl) &&
    item.fileUrl === '/api/resources/v1/editions/' + item.id + '/content' &&
    /\.(ipynb|py|txt|md|pdf|docx|pptx)$/i.test(item.fileName)
}

export async function checkSource(course: number, item: Edition) {
  const { data } = await editions(course)
  const current = data.find(entry => entry.id === item.id)
  if (!current || retiredEditionIds(data).has(item.id) || current.version !== item.version || current.revision !== item.revision)
    throw new Error('资料版本或可见范围已变化，请关闭预览并重新打开最新版。')
}

/** Reuse the authenticated original. Never follow arbitrary file links or call a model. */
export async function previewEdition(course: number, item: Edition) {
  if (!canBuildFrom(item)) throw new Error('请使用本课上传的受支持原件。')
  await checkSource(course, item)
  const office = /\.(docx|pptx)$/i.test(item.fileName)
  const { data } = await request.get<Blob>(item.fileUrl, {
    responseType: 'blob', params: { download: office }, timeout: 90000, skipGlobalErrorMessage: true,
  })
  const type = office ? 'application/octet-stream' : /\.pdf$/i.test(item.fileName) ? 'application/pdf' : 'text/plain'
  if (!(data instanceof Blob) || !data.size || data.type.split(';')[0] !== type)
    throw new Error('原件读取失败，请核对文件和访问权限。')
  if (data.size > 20 * 1024 * 1024) throw new Error('构图仅支持 20 MB 以内的原件。')
  return (await extractLocalGraph(course, new File([data], item.fileName, { type }))).data
}
