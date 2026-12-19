import { useState, useEffect, useCallback } from 'react';
import { useApp } from '../../contexts/AppContext';
import { AnimatedPortal } from '../shared/AnimatedPortal';
import { API_BASE } from '../../config';

interface DiskItem {
  id: string;
  name: string;
  type: 'file' | 'folder';
  size: number;
  url?: string;
  created_at: string;
  updated_at: string;
}

interface Breadcrumb {
  id: string;
  name: string;
}

interface CloudFilePickerProps {
  isOpen: boolean;
  onClose: () => void;
  onSelect: (files: { file_id: string; file_name: string; file_size: number; url: string }[]) => void;
}

function formatBytes(bytes: number) {
  if (bytes === 0) return '0 B';
  const k = 1024;
  const sizes = ['B', 'KB', 'MB', 'GB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
}

function getFileIcon(fileName: string) {
  const ext = fileName.split('.').pop()?.toLowerCase();
  if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg', 'bmp'].includes(ext || '')) {
    return <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>;
  }
  if (['mp4', 'avi', 'mov', 'mkv', 'webm'].includes(ext || '')) {
    return <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><polygon points="23 7 16 12 23 17 23 7"/><rect x="1" y="5" width="15" height="14" rx="2" ry="2"/></svg>;
  }
  if (['mp3', 'wav', 'flac', 'aac', 'ogg'].includes(ext || '')) {
    return <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>;
  }
  if (['zip', 'rar', '7z', 'tar', 'gz'].includes(ext || '')) {
    return <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="3" y="3" width="18" height="18" rx="2"/><line x1="12" y1="6" x2="12" y2="18"/><line x1="8" y1="10" x2="16" y2="10"/><line x1="8" y1="14" x2="16" y2="14"/></svg>;
  }
  return <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M13 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z"/><polyline points="13 2 13 9 20 9"/></svg>;
}

export default function CloudFilePicker({ isOpen, onClose, onSelect }: CloudFilePickerProps) {
  const { token } = useApp();
  const [items, setItems] = useState<DiskItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [currentFolderId, setCurrentFolderId] = useState<string | null>(null);
  const [breadcrumbs, setBreadcrumbs] = useState<Breadcrumb[]>([]);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());

  const fetchItems = useCallback(async (folderId: string | null) => {
    if (!token) return;
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE}/api/disk/items?parent_id=${folderId || 'root'}`, {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (res.ok) {
        setItems(await res.json());
      }
    } catch { /* ignore */ }
    finally { setLoading(false); }
  }, [token]);

  const fetchBreadcrumbs = useCallback(async (folderId: string | null) => {
    if (!token) return;
    if (!folderId) {
      setBreadcrumbs([]);
      return;
    }
    try {
      const res = await fetch(`${API_BASE}/api/disk/folders/${folderId}/path`, {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (res.ok) {
        setBreadcrumbs(await res.json());
      }
    } catch { /* ignore */ }
  }, [token]);

  useEffect(() => {
    if (isOpen) {
      setCurrentFolderId(null);
      setBreadcrumbs([]);
      setSelectedIds(new Set());
    }
  }, [isOpen]);

  useEffect(() => {
    fetchItems(currentFolderId);
    fetchBreadcrumbs(currentFolderId);
  }, [currentFolderId, fetchItems, fetchBreadcrumbs]);

  const handleNavigate = (folderId: string) => {
    setCurrentFolderId(folderId);
    setSelectedIds(new Set());
  };

  const handleBreadcrumb = (index: number) => {
    if (index === -1) {
      setCurrentFolderId(null);
    } else {
      setCurrentFolderId(breadcrumbs[index].id);
    }
    setSelectedIds(new Set());
  };

  const toggleSelect = (id: string) => {
    setSelectedIds(prev => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const handleConfirm = () => {
    const selectedFiles = items.filter(i => selectedIds.has(i.id) && i.type === 'file').map(i => ({
      file_id: i.id,
      file_name: i.name,
      file_size: i.size,
      url: i.url || '',
    }));
    if (selectedFiles.length > 0) {
      onSelect(selectedFiles);
    }
    onClose();
  };

  return (
    <AnimatedPortal isOpen={isOpen}>
      <div className="dialog-overlay" onClick={onClose}>
        <div
          className="dialog cfp-dialog"
          onClick={e => e.stopPropagation()}
          role="dialog"
          aria-modal="true"
          aria-label="从云盘选择文件"
        >
          <div className="dialog__header">
            <span className="dialog__title">从云盘选择文件</span>
            <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm" aria-label="关闭" onClick={onClose}>
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>
              </svg>
            </button>
          </div>

          <div className="cfp-crumbs">
            <button
              type="button"
              className={`cfp-crumb ${currentFolderId === null ? 'is-current' : ''}`}
              onClick={() => handleBreadcrumb(-1)}
            >
              根目录
            </button>
            {breadcrumbs.map((crumb, i) => (
              <span key={crumb.id} className="cfp-crumb-wrap">
                <span className="cfp-crumb-sep">/</span>
                <button
                  type="button"
                  className={`cfp-crumb ${currentFolderId === crumb.id ? 'is-current' : ''}`}
                  onClick={() => handleBreadcrumb(i)}
                >
                  {crumb.name}
                </button>
              </span>
            ))}
          </div>

          <div className="dialog__body cfp-body">
            {loading ? (
              <div className="cfp-hint">加载中…</div>
            ) : items.length === 0 ? (
              <div className="cfp-hint">暂无文件</div>
            ) : (
              items.map(item => {
                const selected = selectedIds.has(item.id);
                return (
                  <div
                    key={item.id}
                    className={`list-item ${selected ? 'list-item--selected' : ''}`}
                    role="button"
                    tabIndex={0}
                    onClick={() => {
                      if (item.type === 'folder') {
                        handleNavigate(item.id);
                      } else {
                        toggleSelect(item.id);
                      }
                    }}
                    onKeyDown={e => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        if (item.type === 'folder') {
                          handleNavigate(item.id);
                        } else {
                          toggleSelect(item.id);
                        }
                      }
                    }}
                  >
                    <span
                      className={`list-item__leading ${item.type === 'folder' ? 'cfp-icon-folder' : 'cfp-icon-file'}`}
                    >
                      {item.type === 'folder' ? (
                        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                          <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>
                        </svg>
                      ) : getFileIcon(item.name)}
                    </span>
                    <div className="list-item__body">
                      <span className="list-item__title truncate">{item.name}</span>
                      {item.type === 'file' && (
                        <span className="list-item__subtitle tabular">{formatBytes(item.size)}</span>
                      )}
                    </div>
                    {item.type === 'file' && (
                      <span
                        className={`cfp-check ${selected ? 'is-on' : ''}`}
                        role="checkbox"
                        aria-checked={selected}
                        onClick={e => { e.stopPropagation(); toggleSelect(item.id); }}
                      >
                        {selected && (
                          <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3">
                            <polyline points="20 6 9 17 4 12"/>
                          </svg>
                        )}
                      </span>
                    )}
                  </div>
                );
              })
            )}
          </div>

          <div className="dialog__actions cfp-actions">
            <span className="cfp-count tabular">
              {selectedIds.size > 0 ? `已选 ${selectedIds.size} 个文件` : '请选择文件'}
            </span>
            <div className="row row--end">
              <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--text" onClick={onClose}>
                取消
              </button>
              <button type="button" className="m3e-btn m3e-btn--filled m3e-btn--sm" onClick={handleConfirm} disabled={selectedIds.size === 0}>
                确定
              </button>
            </div>
          </div>
        </div>
      </div>
    </AnimatedPortal>
  );
}
