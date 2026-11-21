import { useCallback, useEffect, useMemo, useState } from 'react';
import { useParams } from 'react-router-dom';
import { useApp } from '../contexts/AppContext';
import { useToast } from '../components/shared/Toast';
import { API_BASE } from '../config';
import {
  File, FileArchive, FileAudio, FileCode, FileImage, FileSpreadsheet,
  FileText, FileType, FileVideo, Folder, FolderOpen, Download,
  CloudUpload, Loader, ChevronRight, CheckCircle, XCircle, User
} from 'lucide-react';

interface ShareOwner {
  id: string;
  nickname: string;
  avatar?: string;
}

interface ShareInfo {
  code: string;
  type: 'file' | 'folder';
  name: string;
  size: number;
  item_id: string;
  url?: string;
  owner: ShareOwner;
  created_at: string;
}

interface ShareItem {
  id: string;
  parent_id?: string;
  name: string;
  type: 'file' | 'folder';
  size: number;
  url?: string;
  created_at: string;
}

interface Crumb {
  id: string | null;
  name: string;
}

function formatBytes(bytes: number, decimals = 1) {
  if (!bytes || bytes <= 0) return '0 B';
  const k = 1024;
  const sizes = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return `${parseFloat((bytes / Math.pow(k, i)).toFixed(decimals))} ${sizes[i]}`;
}

function formatDate(iso: string) {
  try {
    const d = new Date(iso);
    const now = new Date();
    const sameYear = d.getFullYear() === now.getFullYear();
    return d.toLocaleDateString('zh-CN', {
      year: sameYear ? undefined : 'numeric',
      month: 'short',
      day: 'numeric',
    });
  } catch {
    return '';
  }
}

function FileTypeIcon({ fileName, size = 40 }: { fileName: string; size?: number }) {
  const ext = fileName.split('.').pop()?.toLowerCase();
  if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg', 'bmp', 'ico'].includes(ext || '')) {
    return <FileImage size={size} />;
  }
  if (['zip', 'rar', '7z', 'tar', 'gz', 'bz2'].includes(ext || '')) {
    return <FileArchive size={size} />;
  }
  if (['mp4', 'mkv', 'avi', 'mov', 'wmv', 'flv', 'webm'].includes(ext || '')) {
    return <FileVideo size={size} />;
  }
  if (['mp3', 'wav', 'flac', 'ogg', 'wma', 'aac', 'm4a'].includes(ext || '')) {
    return <FileAudio size={size} />;
  }
  if (['pdf'].includes(ext || '')) {
    return <FileText size={size} />;
  }
  if (['doc', 'docx', 'odt', 'rtf'].includes(ext || '')) {
    return <FileType size={size} />;
  }
  if (['xls', 'xlsx', 'csv', 'ods'].includes(ext || '')) {
    return <FileSpreadsheet size={size} />;
  }
  if (['ppt', 'pptx', 'odp'].includes(ext || '')) {
    return <FileText size={size} />;
  }
  if (['txt', 'log', 'conf', 'ini'].includes(ext || '')) {
    return <FileText size={size} />;
  }
  if (['md', 'markdown'].includes(ext || '')) {
    return <FileCode size={size} />;
  }
  if (['js', 'ts', 'tsx', 'jsx', 'html', 'css', 'go', 'py', 'java', 'c', 'cpp', 'json', 'sh', 'sql', 'kt', 'swift'].includes(ext || '')) {
    return <FileCode size={size} />;
  }
  return <File size={size} />;
}

// ── 图片缩略图 ─────────────────────────────────────────────────────────────
const IMAGE_THUMB_EXTS = new Set(['jpg', 'jpeg', 'png', 'webp', 'bmp', 'gif']);

function isImageName(name: string) {
  const ext = name.split('.').pop()?.toLowerCase() || '';
  return IMAGE_THUMB_EXTS.has(ext);
}

// COS 图片走图片处理参数生成小图, 其它域名直接展示原图(由 CSS cover 控制尺寸)
function buildThumbUrl(url: string) {
  if (!url) return '';
  const isCos = url.includes('myqcloud.com') || url.includes('/api/chat/download');
  if (!isCos) return url;
  const sep = url.includes('?') ? '&' : '?';
  return `${url}${sep}imageMogr2/thumbnail/360x`;
}

function ShareThumb({ url, name, size = 40 }: { url?: string; name: string; size?: number }) {
  const [stage, setStage] = useState<0 | 1 | 2>(0); // 0: 尝试缩略图 1: 原图 2: 失败回退图标
  if (!url || stage === 2) {
    return (
      <span style={{ color: 'var(--brand-blue)', display: 'flex' }}>
        <FileImage size={Math.min(size, 26)} />
      </span>
    );
  }
  const src = stage === 0 ? buildThumbUrl(url) : url;
  const showFallback = name.split('.').pop()?.toLowerCase() === 'gif' && stage === 0;
  return (
    <img
      src={showFallback ? url : src}
      alt=""
      loading="lazy"
      width={size}
      height={size}
      style={{ objectFit: 'cover', borderRadius: 8, flexShrink: 0, border: '1px solid var(--border-light)', background: 'var(--bg-paper)' }}
      onError={() => setStage(s => (s === 0 ? 1 : 2))}
    />
  );
}

export function SharePage() {
  const { code } = useParams<{ code: string }>();
  const { token } = useApp();
  const { showToast } = useToast();

  const [info, setInfo] = useState<ShareInfo | null>(null);
  const [loadState, setLoadState] = useState<'loading' | 'ready' | 'error'>('loading');
  const [errorMsg, setErrorMsg] = useState('');

  // 文件夹浏览状态
  const [items, setItems] = useState<ShareItem[]>([]);
  const [itemsLoading, setItemsLoading] = useState(false);
  const [path, setPath] = useState<Crumb[]>([{ id: null, name: '分享' }]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [transferringIds, setTransferringIds] = useState<Set<string>>(new Set());

  const isLoggedIn = !!token;
  const isAtRoot = path.length <= 1;

  const apiHeaders = useMemo(() => ({
    'Content-Type': 'application/json',
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
  }), [token]);

  const fetchInfo = useCallback(async () => {
    if (!code) return;
    setLoadState('loading');
    setErrorMsg('');
    try {
      const res = await fetch(`${API_BASE}/api/share/${encodeURIComponent(code)}`);
      if (!res.ok) {
        let msg = '分享不存在或已取消';
        try {
          const data = await res.json();
          if (data?.error) msg = data.error;
        } catch { /* ignore */ }
        setErrorMsg(msg);
        setLoadState('error');
        return;
      }
      const data = await res.json();
      setInfo(data);
      setPath([{ id: null, name: data.name || '分享' }]);
      setSelected(new Set());
      setLoadState('ready');
      if (data.type === 'folder') {
        void fetchItems(null);
      }
    } catch {
      setErrorMsg('网络错误，请稍后重试');
      setLoadState('error');
    }
  }, [code]);

  const fetchItems = useCallback(async (parentId: string | null) => {
    setItemsLoading(true);
    try {
      const parent = parentId || 'root';
      const res = await fetch(`${API_BASE}/api/share/${encodeURIComponent(code || '')}/items?parent_id=${encodeURIComponent(parent)}`);
      if (!res.ok) {
        let msg = '加载目录失败';
        try {
          const data = await res.json();
          if (data?.error) msg = data.error;
        } catch { /* ignore */ }
        showToast(msg, 'error');
        setItems([]);
        return;
      }
      setItems(await res.json());
    } catch {
      showToast('网络错误，加载目录失败', 'error');
      setItems([]);
    } finally {
      setItemsLoading(false);
    }
  }, [code, showToast]);

  // 进入子文件夹
  const enterFolder = (item: ShareItem) => {
    setPath(prev => [...prev, { id: item.id, name: item.name }]);
    setSelected(new Set());
    void fetchItems(item.id);
  };

  // 面包屑跳转
  const jumpTo = (index: number) => {
    if (index === path.length - 1) return;
    const next = path.slice(0, index + 1);
    setPath(next);
    setSelected(new Set());
    void fetchItems(next[next.length - 1].id ?? null);
  };

  // 原始 COS 直链下载(新标签页打开, 由浏览器按内容处理)
  const openUrl = (url?: string) => {
    if (!url) return;
    window.open(url, '_blank', 'noopener');
  };

  // 转存单个条目 / 批量转存
  const handleTransfer = useCallback(async (ids: string[]) => {
    if (!token || !code || ids.length === 0) return;
    setTransferringIds(prev => {
      const s = new Set(prev);
      ids.forEach(id => s.add(id));
      return s;
    });
    try {
      const res = await fetch(`${API_BASE}/api/disk/share/${encodeURIComponent(code)}/transfer`, {
        method: 'POST',
        headers: apiHeaders,
        body: JSON.stringify({ item_ids: ids, target_parent_id: 'root' }),
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok) {
        const skippedCount = data?.skipped?.length || 0;
        const msg = skippedCount > 0
          ? `转存成功${data?.transferred?.length ? ` ${data.transferred.length} 项` : ''}，${skippedCount} 项此前已转存过`
          : '转存成功，已保存到云盘根目录';
        showToast(msg, 'success');
        setSelected(new Set());
      } else if (res.status === 401) {
        showToast('登录已过期，请重新登录后再转存', 'error');
      } else {
        showToast(data?.error || '转存失败', 'error');
      }
    } catch {
      showToast('网络错误，转存失败', 'error');
    } finally {
      setTransferringIds(new Set());
    }
  }, [token, code, apiHeaders, showToast]);

  const transferWholeRoot = () => {
    if (!info) return;
    void handleTransfer([info.item_id]);
  };

  useEffect(() => {
    void fetchInfo();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [code]);

  // 选中处理
  const toggleSelect = (id: string) => {
    setSelected(prev => {
      const s = new Set(prev);
      if (s.has(id)) s.delete(id);
      else s.add(id);
      return s;
    });
  };

  const toggleSelectAll = () => {
    setSelected(prev => {
      const fileIds = items.map(i => i.id);
      const allSelected = fileIds.length > 0 && fileIds.every(id => prev.has(id));
      const s = new Set(prev);
      if (allSelected) {
        fileIds.forEach(id => s.delete(id));
      } else {
        fileIds.forEach(id => s.add(id));
      }
      return s;
    });
  };

  const isAllSelected = items.length > 0 && items.every(i => selected.has(i.id));

  // ---------- loading ----------
  if (loadState === 'loading') {
    return (
      <div className="sp-page">
        <div className="sp-card sp-center">
          <Loader size={28} className="sp-spin" style={{ color: 'var(--brand-blue)' }} />
          <p style={{ marginTop: 12, color: 'var(--text-secondary)', fontSize: 14 }}>加载分享内容中…</p>
        </div>
      </div>
    );
  }

  // ---------- error ----------
  if (loadState === 'error') {
    return (
      <div className="sp-page">
        <div className="sp-card sp-center">
          <XCircle size={46} style={{ color: 'var(--text-secondary)' }} />
          <h2 style={{ marginTop: 16, fontSize: 18, fontWeight: 700 }}>无法打开分享</h2>
          <p style={{ marginTop: 8, color: 'var(--text-secondary)', fontSize: 14, textAlign: 'center', lineHeight: 1.6 }}>
            {errorMsg}
          </p>
        </div>
      </div>
    );
  }

  if (!info) return null;

  // ---------- file share ----------
  if (info.type === 'file') {
    return (
      <div className="sp-page">
        <div className="sp-card">
          <div className="sp-header">
            <div className="sp-brand">
              <span className="sp-logo-dot" />
              Brandy 分享
            </div>
            <div className="sp-owner">
              {info.owner.avatar ? (
                <img src={info.owner.avatar} alt="" className="sp-avatar" referrerPolicy="no-referrer" />
              ) : (
                <span className="sp-avatar sp-avatar-text"><User size={14} /></span>
              )}
              <div className="sp-owner-text">
                <span className="sp-owner-name">{info.owner.nickname || '用户'}</span>
                <span className="sp-owner-date">分享于 {formatDate(info.created_at)}</span>
              </div>
            </div>
          </div>

          <div className="sp-body sp-file-body">
            <div className="sp-file-icon">
              {isImageName(info.name) ? (
                <ShareThumb url={info.url} name={info.name} size={112} />
              ) : (
                <FileTypeIcon fileName={info.name} size={64} />
              )}
            </div>
            <h1 className="sp-file-name" title={info.name}>{info.name}</h1>
            <p className="sp-file-size">{formatBytes(info.size)}</p>

            <div className="sp-actions-row">
              {info.url && (
                <button className="sp-btn sp-btn-primary" onClick={() => openUrl(info.url)}>
                  <Download size={17} />
                  下载
                </button>
              )}
              {isLoggedIn && (
                <button
                  className="sp-btn sp-btn-primary sp-btn-blue"
                  onClick={() => void handleTransfer([info.item_id])}
                  disabled={transferringIds.has(info.item_id)}
                >
                  <CloudUpload size={17} />
                  {transferringIds.has(info.item_id) ? '转存中…' : '转存到云盘'}
                </button>
              )}
            </div>
          </div>
        </div>
        <style>{spStyles}</style>
      </div>
    );
  }

  // ---------- folder share ----------
  const totalSelectedSize = items.filter(i => selected.has(i.id)).reduce((s, i) => s + i.size, 0);

  return (
    <div className="sp-page">
      <div className="sp-card">
        <div className="sp-header">
          <div className="sp-brand">
            <span className="sp-logo-dot" />
            Brandy 分享
          </div>
          <div className="sp-owner">
            {info.owner.avatar ? (
              <img src={info.owner.avatar} alt="" className="sp-avatar" referrerPolicy="no-referrer" />
            ) : (
              <span className="sp-avatar sp-avatar-text"><User size={14} /></span>
            )}
            <div className="sp-owner-text">
              <span className="sp-owner-name">{info.owner.nickname || '用户'} 分享了文件夹</span>
              <span className="sp-owner-date">分享于 {formatDate(info.created_at)}</span>
            </div>
          </div>
        </div>

        <div className="sp-folder-head">
          <div className="sp-folder-title-row">
            <FolderOpen size={40} style={{ color: 'var(--brand-blue)', flexShrink: 0 }} />
            <div className="sp-folder-info" style={{ flex: 1, minWidth: 0 }}>
              <h1 className="sp-folder-name" title={info.name}>{info.name}</h1>
              <p className="sp-folder-meta">
                {info.size > 0 ? formatBytes(info.size) : '空文件夹'} · 公开分享
              </p>
            </div>
            {isAtRoot && isLoggedIn && (
              <button
                className="sp-btn sp-btn-primary sp-btn-blue sp-btn-sm"
                onClick={transferWholeRoot}
                disabled={transferringIds.has(info.item_id)}
              >
                <CloudUpload size={15} />
                {transferringIds.has(info.item_id) ? '转存中…' : '转存整个文件夹'}
              </button>
            )}
          </div>
        </div>

        {/* 工具条: 面包屑 + 多选 */}
        <div className="sp-toolbar">
          <div className="sp-breadcrumbs">
            {path.map((c, i) => (
              <span key={`${c.id ?? 'root'}-${i}`} className="sp-crumb">
                {i > 0 && <ChevronRight size={13} style={{ color: 'var(--text-secondary)' }} />}
                <button
                  className={`sp-crumb-btn${i === path.length - 1 ? ' sp-crumb-current' : ''}`}
                  onClick={() => jumpTo(i)}
                >
                  {i === 0 ? '根目录' : c.name}
                </button>
              </span>
            ))}
          </div>

          <div className="sp-tool-actions">
            {isLoggedIn && items.length > 0 && (
              <button className="sp-checkall-btn" onClick={toggleSelectAll}>
                <span className={`sp-checkbox${isAllSelected ? ' sp-checkbox-on' : ''}`}>
                  {isAllSelected && <CheckCircle size={13} />}
                </span>
                全选
              </button>
            )}
            {isLoggedIn && selected.size > 0 && (
              <button
                className="sp-btn sp-btn-primary sp-btn-blue sp-btn-sm"
                onClick={() => void handleTransfer(Array.from(selected))}
              >
                <CloudUpload size={15} />
                转存所选 ({selected.size})
              </button>
            )}
          </div>
        </div>

        {/* 文件列表 */}
        <div className="sp-list">
          {itemsLoading && (
            <div className="sp-list-loading"><Loader size={20} className="sp-spin" /></div>
          )}
          {!itemsLoading && items.length === 0 && (
            <div className="sp-empty">
              <FolderOpen size={40} style={{ color: 'var(--text-secondary)', opacity: 0.6 }} />
              <p>此文件夹为空</p>
            </div>
          )}
          {!itemsLoading && items.map(item => (
            <div
              key={item.id}
              className={`sp-row${selected.has(item.id) ? ' sp-row-selected' : ''}`}
              onClick={() => item.type === 'folder' && enterFolder(item)}
            >
              {isLoggedIn && (
                <span
                  className={`sp-checkbox${selected.has(item.id) ? ' sp-checkbox-on' : ''}`}
                  onClick={(e) => { e.stopPropagation(); toggleSelect(item.id); }}
                >
                  {selected.has(item.id) && <CheckCircle size={13} />}
                </span>
              )}
              <div className="sp-row-icon">
                {item.type === 'folder' ? (
                  <Folder size={26} />
                ) : isImageName(item.name) && item.size < 8 * 1024 * 1024 ? (
                  <ShareThumb url={item.url} name={item.name} size={40} />
                ) : (
                  <FileTypeIcon fileName={item.name} size={26} />
                )}
              </div>
              <div className="sp-row-main">
                <div className="sp-row-name" title={item.name}>{item.name}</div>
                <div className="sp-row-meta">
                  {item.type === 'folder' ? '文件夹' : formatBytes(item.size)}
                </div>
              </div>
              <div className="sp-row-actions" onClick={(e) => e.stopPropagation()}>
                {item.type === 'file' && item.url && (
                  <button
                    className="sp-icon-btn"
                    title="下载"
                    onClick={() => openUrl(item.url)}
                  >
                    <Download size={16} />
                  </button>
                )}
                {isLoggedIn && (
                  <button
                    className="sp-btn sp-btn-primary sp-btn-sm sp-btn-outline"
                    onClick={() => void handleTransfer([item.id])}
                    disabled={transferringIds.has(item.id)}
                  >
                    {transferringIds.has(item.id) ? '转存中…' : item.type === 'folder' ? '转存' : '转存'}
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>

        {isLoggedIn && selected.size > 0 && (
          <div className="sp-selected-bar">
            <span>已选 {selected.size} 项 · {formatBytes(totalSelectedSize)}</span>
            <button className="sp-btn sp-btn-primary sp-btn-blue sp-btn-sm" onClick={() => void handleTransfer(Array.from(selected))}>
              <CloudUpload size={15} />
              转存所选
            </button>
          </div>
        )}
      </div>
      <style>{spStyles}</style>
    </div>
  );
}

const spStyles = `
.sp-page {
  min-height: 100vh;
  background:
    radial-gradient(120% 70% at 50% -10%,
      color-mix(in srgb, var(--md-sys-color-primary-container) 55%, transparent) 0%,
      transparent 60%),
    var(--md-sys-color-surface);
  display: flex;
  justify-content: center;
  padding: 32px 16px 48px;
  overflow-y: auto;
}
.sp-card {
  width: min(760px, 100%);
  background: var(--md-sys-color-surface-container-low);
  border: 1px solid var(--md-sys-color-outline-variant);
  border-radius: var(--md-sys-shape-corner-extra-large);
  box-shadow: var(--md-sys-elevation-2);
  overflow: hidden;
  align-self: flex-start;
}
.sp-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 72px 24px;
}
.sp-spin { animation: sp-rotate 1s linear infinite; }
@keyframes sp-rotate { to { transform: rotate(360deg); } }
.sp-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 20px;
  border-bottom: 1px solid var(--md-sys-color-outline-variant);
  background: transparent;
  flex-wrap: wrap;
}
.sp-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  font: var(--md-sys-typescale-title-medium);
  color: var(--md-sys-color-on-surface);
}
.sp-logo-dot {
  width: 12px; height: 12px; border-radius: var(--md-sys-shape-corner-full);
  background: var(--md-sys-color-primary);
  display: inline-block;
}
.sp-owner { display: flex; align-items: center; gap: 12px; min-width: 0; }
.sp-avatar {
  width: 36px; height: 36px; border-radius: var(--md-sys-shape-corner-full);
  object-fit: cover;
  background: var(--md-sys-color-primary-container);
  display: flex; align-items: center; justify-content: center;
  color: var(--md-sys-color-on-primary-container); flex-shrink: 0;
}
.sp-avatar-text { font: var(--md-sys-typescale-title-small); }
.sp-owner-text { display: flex; flex-direction: column; line-height: 1.3; min-width: 0; }
.sp-owner-name { font: var(--md-sys-typescale-title-small); color: var(--md-sys-color-on-surface); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.sp-owner-date { font: var(--md-sys-typescale-body-small); color: var(--md-sys-color-on-surface-variant); }

/* file body */
.sp-body { padding: 40px 24px; }
.sp-file-body { display: flex; flex-direction: column; align-items: center; text-align: center; }
.sp-file-icon {
  width: 128px; height: 128px; border-radius: var(--md-sys-shape-corner-extra-large);
  background: var(--md-sys-color-primary-container);
  border: none;
  display: flex; align-items: center; justify-content: center;
  color: var(--md-sys-color-on-primary-container);
}
.sp-file-name { font: var(--md-sys-typescale-title-large); margin-top: 20px; max-width: 100%; word-break: break-all; color: var(--md-sys-color-on-surface); }
.sp-file-size { font: var(--md-sys-typescale-body-medium); color: var(--md-sys-color-on-surface-variant); margin-top: 6px; }
.sp-actions-row { display: flex; gap: 10px; margin-top: 26px; flex-wrap: wrap; justify-content: center; }
.sp-btn {
  display: inline-flex; align-items: center; justify-content: center; gap: 8px;
  min-height: 44px; padding: 10px 22px; border-radius: var(--md-sys-shape-corner-full);
  font: var(--md-sys-typescale-label-large);
  border: 1px solid transparent; cursor: pointer;
  transition: background-color var(--md-sys-motion-effects),
    transform var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-expressive-spatial-fast);
  background: var(--md-sys-color-surface-container-high);
  color: var(--md-sys-color-on-surface);
  white-space: nowrap;
}
.sp-btn:hover { background: var(--md-sys-color-surface-container-highest); }
.sp-btn:active { transform: scale(0.97); }
.sp-btn:disabled { opacity: 0.5; cursor: not-allowed; transform: none; }
.sp-btn-primary { background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container); }
.sp-btn-blue { background: var(--md-sys-color-primary); color: var(--md-sys-color-on-primary); }
.sp-btn-blue:hover { background: color-mix(in srgb, var(--md-sys-color-primary) 90%, var(--md-sys-color-on-primary)); }
.sp-btn-outline { background: transparent; border-color: var(--md-sys-color-outline); color: var(--md-sys-color-primary); }
.sp-btn-sm { min-height: 36px; padding: 8px 16px; font: var(--md-sys-typescale-label-medium); }

/* folder */
.sp-folder-head { padding: 20px 20px 0; }
.sp-folder-title-row { display: flex; align-items: center; gap: 14px; }
.sp-folder-info { min-width: 0; }
.sp-folder-name { font: var(--md-sys-typescale-title-medium); color: var(--md-sys-color-on-surface); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.sp-folder-meta { font: var(--md-sys-typescale-body-small); color: var(--md-sys-color-on-surface-variant); margin-top: 4px; }
.sp-toolbar {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 10px 20px; border-bottom: 1px solid var(--md-sys-color-outline-variant); flex-wrap: wrap;
}
.sp-breadcrumbs { display: flex; align-items: center; gap: 2px; flex-wrap: wrap; min-width: 0; }
.sp-crumb { display: inline-flex; align-items: center; gap: 2px; max-width: 180px; }
.sp-crumb-btn {
  background: none; border: none; cursor: pointer;
  font: var(--md-sys-typescale-label-medium); color: var(--md-sys-color-on-surface-variant);
  padding: 6px 10px; border-radius: var(--md-sys-shape-corner-full); max-width: 100%;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
  transition: background-color var(--md-sys-motion-effects);
}
.sp-crumb-btn:hover { background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent); color: var(--md-sys-color-on-surface); }
.sp-crumb-current { color: var(--md-sys-color-primary); }
.sp-tool-actions { display: flex; align-items: center; gap: 10px; }
.sp-checkall-btn {
  display: inline-flex; align-items: center; gap: 6px;
  background: none; border: none; cursor: pointer;
  font: var(--md-sys-typescale-label-medium); color: var(--md-sys-color-on-surface-variant);
  padding: 6px 12px; border-radius: var(--md-sys-shape-corner-full);
}
.sp-checkall-btn:hover { background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent); }

.sp-list { padding: 8px 12px 12px; }
.sp-list-loading { display: flex; justify-content: center; padding: 40px 0; }
.sp-row {
  display: flex; align-items: center; gap: 12px;
  min-height: 56px; padding: 8px 12px; border-radius: var(--md-sys-shape-corner-medium);
  cursor: pointer;
  transition: background-color var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-standard);
}
.sp-row:hover { background: color-mix(in srgb, var(--md-sys-color-on-surface) 6%, transparent); }
.sp-row-selected { background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container); }
.sp-row-selected .sp-row-name,
.sp-row-selected .sp-row-meta { color: var(--md-sys-color-on-secondary-container); }
.sp-checkbox {
  width: 20px; height: 20px; border-radius: 6px;
  border: 1.5px solid var(--md-sys-color-outline);
  display: flex; align-items: center; justify-content: center;
  flex-shrink: 0; color: var(--md-sys-color-on-primary); background: transparent;
  cursor: pointer;
  transition: background-color var(--md-sys-motion-effects), border-color var(--md-sys-motion-effects);
}
.sp-checkbox:hover { border-color: var(--md-sys-color-primary); }
.sp-checkbox-on { background: var(--md-sys-color-primary); border-color: var(--md-sys-color-primary); }
.sp-row-icon { color: var(--md-sys-color-primary); display: flex; flex-shrink: 0; }
.sp-row-main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.sp-row-name { font: var(--md-sys-typescale-title-small); color: var(--md-sys-color-on-surface); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.sp-row-meta { font: var(--md-sys-typescale-body-small); color: var(--md-sys-color-on-surface-variant); }
.sp-row-actions { display: flex; align-items: center; gap: 6px; flex-shrink: 0; }
.sp-icon-btn {
  width: 40px; height: 40px; border-radius: var(--md-sys-shape-corner-full);
  display: flex; align-items: center; justify-content: center;
  background: none; border: none; cursor: pointer;
  color: var(--md-sys-color-on-surface-variant);
  transition: background-color var(--md-sys-motion-effects), color var(--md-sys-motion-effects);
}
.sp-icon-btn:hover { background: color-mix(in srgb, var(--md-sys-color-on-surface) 10%, transparent); color: var(--md-sys-color-primary); }
.sp-empty { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 48px 0; color: var(--md-sys-color-on-surface-variant); font: var(--md-sys-typescale-body-medium); }
.sp-selected-bar {
  position: sticky; bottom: 12px;
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  margin: 8px 12px 12px; padding: 12px 16px;
  border-radius: var(--md-sys-shape-corner-full);
  background: var(--md-sys-color-surface-container-high);
  border: none;
  box-shadow: var(--md-sys-elevation-2);
  font: var(--md-sys-typescale-label-large); color: var(--md-sys-color-on-surface);
}
@media (max-width: 560px) {
  .sp-page { padding: 16px 8px 32px; }
  .sp-header { padding: 12px 14px; }
  .sp-body { padding: 28px 16px; }
  .sp-folder-head { padding: 16px 16px 0; }
  .sp-toolbar { padding: 10px 16px; }
  .sp-row-actions .sp-btn-sm { font-size: 11.5px; padding: 5px 8px; }
}
`;
