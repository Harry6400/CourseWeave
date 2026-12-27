const chineseNumber = (value: number) => {
  const digits = ['零', '一', '二', '三', '四', '五', '六', '七', '八', '九']
  if (value < 10) return digits[value]
  if (value < 20) return `十${value % 10 ? digits[value % 10] : ''}`
  if (value < 100) return `${digits[Math.floor(value / 10)]}十${value % 10 ? digits[value % 10] : ''}`
  return String(value)
}

// Only remove the exact prefix inserted by the catalog editor, and only on surfaces
// that already render the chapter code separately. Never edit the saved title.
export function catalogPrefix(code: string, section: boolean) {
  if (!code) return ''
  if (!section) return '第' + code + '章 '
  const index = code.match(/\.(\d+)$/)?.[1]
  return index ? code + ' 第' + chineseNumber(Number(index)) + '节 ' : ''
}

export function lessonTitle(title: string, code: string, section: boolean) {
  const prefix = catalogPrefix(code, section)
  return prefix && title.startsWith(prefix) ? title.slice(prefix.length).trim() || title : title
}
