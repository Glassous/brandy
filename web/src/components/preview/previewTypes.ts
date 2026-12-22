export type PreviewType =
  | 'image'
  | 'video'
  | 'audio'
  | 'pdf'
  | 'markdown'
  | 'html'
  | 'csv'
  | 'code'
  | 'text'
  | 'font'
  | 'calendar'
  | 'contact'
  | 'lyrics'
  | 'archive'
  | 'office'
  | 'epub'
  | 'other';

export interface PreviewItem {
  id: string;
  url: string;
  name: string;
  size: number;
  type?: PreviewType;
  /** Optional origin metadata for context-specific actions (e.g. Chat save to disk) */
  cosKey?: string;
  source?: 'chat' | 'disk' | 'share';
  /** Optional poster/thumbnail URL for instant zero-flicker Flip transition backing */
  posterUrl?: string;
  /** Optional artist / album metadata for audio */
  artist?: string;
  album?: string;
}

export interface OpenPreviewOptions {
  items: PreviewItem[];
  index: number;
  /** Live source DOM element for true GSAP Flip shared-element transition */
  sourceEl?: HTMLElement | null;
  /** Optional extra action callbacks for the active preview bar */
  onSaveToCloud?: (item: PreviewItem) => Promise<boolean> | boolean;
  onAddToStickers?: (item: PreviewItem) => Promise<void> | void;
  savedUrls?: Set<string>;
}

const IMAGE_EXTS = new Set([
  'jpg', 'jpeg', 'png', 'gif', 'webp', 'svg', 'bmp', 'ico', 'avif', 'heic', 'heif', 'jfif', 'tiff', 'tif',
]);

const VIDEO_EXTS = new Set([
  'mp4', 'm4v', 'mkv', 'webm', 'mov', 'avi', 'wmv', 'flv', 'ts', 'mts', '3gp', 'ogv', 'mpeg', 'mpg',
]);

const AUDIO_EXTS = new Set([
  'mp3', 'wav', 'flac', 'ogg', 'opus', 'm4a', 'aac', 'wma', 'aiff', 'aif', 'amr', 'mid', 'midi', 'ape', 'wv', 'mka',
]);

const CODE_EXTS = new Set([
  'js', 'mjs', 'cjs', 'jsx', 'ts', 'tsx', 'py', 'pyw', 'java', 'kt', 'kts', 'c', 'h',
  'cpp', 'cc', 'cxx', 'hpp', 'cs', 'go', 'rs', 'swift', 'rb', 'php', 'sql', 'sh', 'bash',
  'zsh', 'bat', 'cmd', 'ps1', 'xml', 'yaml', 'yml', 'json', 'json5', 'jsonc', 'ini', 'conf',
  'cfg', 'properties', 'toml', 'css', 'scss', 'sass', 'less', 'vue', 'svelte', 'astro',
  'gradle', 'proto', 'graphql', 'gql', 'r', 'lua', 'perl', 'pl', 'dart', 'zig', 'nim',
  'dockerfile', 'makefile', 'env', 'gitignore', 'editorconfig',
]);

const TEXT_EXTS = new Set(['txt', 'log', 'rtf', 'nfo', 'tex', 'bib', 'diff', 'patch']);
const MARKDOWN_EXTS = new Set(['md', 'markdown', 'mdx']);
const HTML_EXTS = new Set(['html', 'htm', 'xhtml']);
const CSV_EXTS = new Set(['csv', 'tsv']);
const FONT_EXTS = new Set(['ttf', 'otf', 'woff', 'woff2']);
const ARCHIVE_EXTS = new Set(['zip', 'rar', '7z', 'tar', 'gz', 'bz2', 'xz', 'tgz', 'iso']);
const OFFICE_EXTS = new Set(['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'odt', 'ods', 'odp']);

export function getFileExtension(name: string): string {
  const clean = name.split('?')[0].split('#')[0];
  const base = clean.split('/').pop() || clean;
  const lower = base.toLowerCase();
  if (lower === 'dockerfile') return 'dockerfile';
  if (lower === 'makefile') return 'makefile';
  if (lower.startsWith('.') && !lower.slice(1).includes('.')) return lower.slice(1);
  const idx = lower.lastIndexOf('.');
  return idx >= 0 ? lower.slice(idx + 1) : '';
}

export function inferPreviewType(name: string, hintType?: string): PreviewType {
  const ext = getFileExtension(name);
  if (IMAGE_EXTS.has(ext)) return 'image';
  if (VIDEO_EXTS.has(ext)) return 'video';
  if (AUDIO_EXTS.has(ext)) return 'audio';
  if (ext === 'pdf') return 'pdf';
  if (MARKDOWN_EXTS.has(ext)) return 'markdown';
  if (HTML_EXTS.has(ext)) return 'html';
  if (CSV_EXTS.has(ext)) return 'csv';
  if (FONT_EXTS.has(ext)) return 'font';
  if (ext === 'ics' || ext === 'ical') return 'calendar';
  if (ext === 'vcf' || ext === 'vcard') return 'contact';
  if (ext === 'lrc') return 'lyrics';
  if (ext === 'srt' || ext === 'vtt') return 'text';
  if (ext === 'epub') return 'epub';
  if (ARCHIVE_EXTS.has(ext)) return 'archive';
  if (OFFICE_EXTS.has(ext)) return 'office';
  if (CODE_EXTS.has(ext)) return 'code';
  if (TEXT_EXTS.has(ext)) return 'text';

  if (hintType === 'image' || hintType === 'video' || hintType === 'audio') {
    return hintType;
  }
  return 'other';
}

export function isContinuousMedia(type: PreviewType): boolean {
  return type === 'audio' || type === 'video';
}

export function isVisualFlipType(type: PreviewType): boolean {
  return type === 'image' || type === 'video';
}

export function isTextBasedType(type: PreviewType): boolean {
  return (
    type === 'code' ||
    type === 'text' ||
    type === 'markdown' ||
    type === 'html' ||
    type === 'csv' ||
    type === 'calendar' ||
    type === 'contact' ||
    type === 'lyrics'
  );
}

export function getPreviewTypeLabel(type: PreviewType, name?: string): string {
  const ext = name ? getFileExtension(name).toUpperCase() : '';
  switch (type) {
    case 'image': return ext || '图片';
    case 'video': return ext || '视频';
    case 'audio': return ext || '音频';
    case 'pdf': return 'PDF 文档';
    case 'markdown': return 'Markdown';
    case 'html': return 'HTML 网页';
    case 'csv': return ext === 'TSV' ? 'TSV 表格' : 'CSV 表格';
    case 'code': return ext ? `${ext} 代码` : '代码';
    case 'text': return ext || '文本';
    case 'font': return ext ? `${ext} 字体` : '字体';
    case 'calendar': return '日历 (ICS)';
    case 'contact': return '联系人 (vCard)';
    case 'lyrics': return '歌词 (LRC)';
    case 'archive': return ext ? `${ext} 压缩包` : '压缩包';
    case 'office': return ext ? `${ext} 文档` : 'Office 文档';
    case 'epub': return 'EPUB 电子书';
    default: return ext || '文件';
  }
}

export function formatBytes(bytes: number, decimals = 1): string {
  if (!bytes || bytes <= 0) return '0 B';
  const k = 1024;
  const sizes = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(sizes.length - 1, Math.floor(Math.log(bytes) / Math.log(k)));
  return `${parseFloat((bytes / Math.pow(k, i)).toFixed(decimals))} ${sizes[i]}`;
}

export function formatDuration(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return '0:00';
  const total = Math.floor(seconds);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  }
  return `${m}:${String(s).padStart(2, '0')}`;
}

/** Formats we show a large-file warning gate for before fetching/loading */
export function shouldGateLargeFile(
  item: PreviewItem,
  type: PreviewType,
  thresholdMb: number
): boolean {
  if (thresholdMb <= 0) return false;
  if (!item.size || item.size <= 0) return false;
  if (item.url.startsWith('blob:') || item.url.startsWith('data:')) return false;
  // Don't gate archive/office/other cards since they don't auto-download on preview
  if (type === 'archive' || type === 'office' || type === 'epub' || type === 'other') return false;
  return item.size >= thresholdMb * 1024 * 1024;
}

/** Best-effort check for browsers' built-in audio/video MIME support hint */
export function isPossiblyUnsupportedCodec(name: string): boolean {
  const ext = getFileExtension(name);
  return ['mkv', 'avi', 'wmv', 'flv', 'ape', 'wma', 'wv', 'amr'].includes(ext);
}
