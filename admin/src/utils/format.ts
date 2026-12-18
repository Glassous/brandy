export function formatBytes(bytes?: number | null): string {
  if (!bytes || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const value = bytes / Math.pow(1024, i);
  return `${value >= 100 ? Math.round(value).toString() : value.toFixed(1)} ${units[i]}`;
}

export function formatDateTime(iso?: string | null): string {
  if (!iso) return '-';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '-';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function formatNumber(n?: number | null): string {
  if (n === undefined || n === null) return '0';
  return n.toLocaleString('zh-CN');
}

/** 获取昵称/用户名首字符用于头像兜底 */
export function nameInitial(name?: string): string {
  const s = (name ?? '').trim();
  if (!s) return '?';
  return Array.from(s)[0]!.toUpperCase();
}

/** 从响应时间字符串解析小时差，用于倒计时等无需处理的场景统一入口 */
export function isValidTime(iso?: string): boolean {
  if (!iso) return false;
  return !Number.isNaN(new Date(iso).getTime());
}
