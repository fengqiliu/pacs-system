/**
 * 模态类型映射
 */
export const MODALITY_MAP: Record<string, string> = {
  CT: '计算机断层扫描',
  MR: '磁共振成像',
  CR: '计算机 X 线摄影',
  DR: '数字 X 线摄影',
  US: '超声',
  NM: '核医学',
  MG: '乳腺 X 线',
  DX: '数字 X 射线',
  RF: '射频成像',
  XA: 'X 射线血管造影',
  PT: '正电子发射断层扫描',
  OT: '其他',
}

/**
 * 报告状态映射
 */
export const REPORT_STATUS_MAP: Record<string, { text: string; color: string }> = {
  NONE: { text: '未报告', color: 'default' },
  DRAFT: { text: '草稿', color: 'blue' },
  AUDITED: { text: '已审核', color: 'green' },
  PUBLISHED: { text: '已发布', color: 'cyan' },
}

/**
 * 性别映射
 */
export const SEX_MAP: Record<string, string> = {
  M: '男',
  F: '女',
  O: '其他',
  '': '未知',
}

/**
 * 格式化日期
 */
export function formatDate(date: string | number | Date): string {
  if (!date) return '-'
  const d = new Date(date)
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/**
 * 格式化日期时间
 */
export function formatDateTime(date: string | number | Date): string {
  if (!date) return '-'
  const d = new Date(date)
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const hour = String(d.getHours()).padStart(2, '0')
  const minute = String(d.getMinutes()).padStart(2, '0')
  return `${year}-${month}-${day} ${hour}:${minute}`
}

/**
 * 格式化 DICOM 日期 (yyyyMMdd -> yyyy-MM-dd)
 */
export function formatDicomDate(dateStr: string): string {
  if (!dateStr || dateStr.length !== 8) return dateStr || '-'
  return `${dateStr.slice(0, 4)}-${dateStr.slice(4, 6)}-${dateStr.slice(6, 8)}`
}

/**
 * 格式化 DICOM 时间 (HHmmss -> HH:mm:ss)
 */
export function formatDicomTime(timeStr: string): string {
  if (!timeStr || timeStr.length < 6) return timeStr || '-'
  return `${timeStr.slice(0, 2)}:${timeStr.slice(2, 4)}:${timeStr.slice(4, 6)}`
}

/**
 * 格式化文件大小
 */
export function formatFileSize(bytes: number): string {
  if (bytes === 0) return '0 B'
  const k = 1024
  const sizes = ['B', 'KB', 'MB', 'GB', 'TB']
  const i = Math.floor(Math.log(bytes) / Math.log(k))
  return (bytes / Math.pow(k, i)).toFixed(2) + ' ' + sizes[i]
}

/**
 * 防抖函数
 */
export function debounce<T extends (...args: any[]) => any>(
  func: T,
  wait: number
): (...args: Parameters<T>) => void {
  let timeout: NodeJS.Timeout | null = null
  return (...args: Parameters<T>) => {
    if (timeout) clearTimeout(timeout)
    timeout = setTimeout(() => func(...args), wait)
  }
}

/**
 * 获取 URL 参数
 */
export function getUrlParam(name: string): string | null {
  const params = new URLSearchParams(window.location.search)
  return params.get(name)
}
