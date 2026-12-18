import { useRef, useEffect } from 'react';
import '../../styles/chat-extras.css';

export interface PendingFile {
  id: string;
  file?: File;
  previewUrl: string;
  fileType: 'image' | 'video' | 'audio' | 'file';
  fileName: string;
  fileSize: number;
  source: 'local' | 'cloud';
  cloudItem?: { file_id: string; file_name: string; file_size: number; url: string };
  uploadProgress?: number;
  uploadStatus?: 'pending' | 'uploading' | 'done' | 'error';
}

interface PendingFilesBarProps {
  files: PendingFile[];
  sendMode: 'independent' | 'combined';
  onRemove: (id: string) => void;
  onModeChange: (mode: 'independent' | 'combined') => void;
  isSending: boolean;
}

function getFileIcon(fileName: string) {
  const ext = fileName.split('.').pop()?.toLowerCase();
  if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg', 'bmp'].includes(ext || '')) {
    return <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>;
  }
  if (['mp4', 'avi', 'mov', 'mkv', 'webm'].includes(ext || '')) {
    return <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><polygon points="23 7 16 12 23 17 23 7"/><rect x="1" y="5" width="15" height="14" rx="2" ry="2"/></svg>;
  }
  if (['mp3', 'wav', 'flac', 'aac', 'ogg'].includes(ext || '')) {
    return <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>;
  }
  return <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M13 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z"/><polyline points="13 2 13 9 20 9"/></svg>;
}

export default function PendingFilesBar({ files, sendMode, onRemove, onModeChange, isSending }: PendingFilesBarProps) {
  const scrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (scrollRef.current) {
      scrollRef.current.scrollLeft = scrollRef.current.scrollWidth;
    }
  }, [files.length]);

  if (files.length === 0) return null;

  return (
    <div className="pf-bar">
      <div className="pf-top">
        {files.length > 1 ? (
          <div className="pill-tabs pf-modes" role="tablist" aria-label="发送方式">
            <button
              type="button"
              role="tab"
              aria-selected={sendMode === 'independent'}
              className={`pill-tab ${sendMode === 'independent' ? 'is-active' : ''}`}
              onClick={() => onModeChange('independent')}
              disabled={isSending}
            >
              分开发送
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={sendMode === 'combined'}
              className={`pill-tab ${sendMode === 'combined' ? 'is-active' : ''}`}
              onClick={() => onModeChange('combined')}
              disabled={isSending}
            >
              合并发送
            </button>
          </div>
        ) : <div />}
        <span className="pf-count tabular">{files.length} 个文件</span>
      </div>

      <div ref={scrollRef} className="pf-scroll">
        {files.map(f => (
          <div
            key={f.id}
            className={`pf-item ${isSending && f.uploadStatus === 'done' ? 'is-dimmed' : ''}`}
          >
            {f.fileType === 'image' || f.fileType === 'video' ? (
              <img
                src={f.previewUrl}
                alt={f.fileName}
                className="pf-item__media"
              />
            ) : (
              <div className="pf-item__file">
                {getFileIcon(f.fileName)}
                <span className="pf-item__name">{f.fileName}</span>
              </div>
            )}

            {f.fileType === 'video' && (
              <div className="pf-item__veil" aria-hidden="true">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="white">
                  <polygon points="8,5 19,12 8,19" />
                </svg>
              </div>
            )}

            {(f.uploadStatus === 'uploading' || f.uploadStatus === 'pending') && isSending && (
              <div className="pf-item__progress">
                <div
                  className="pf-item__progress-bar"
                  style={{ width: `${f.uploadProgress || 0}%` }}
                />
              </div>
            )}

            {f.uploadStatus === 'done' && isSending && (
              <div className="pf-item__veil pf-item__veil--done" aria-hidden="true">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3">
                  <polyline points="20 6 9 17 4 12"/>
                </svg>
              </div>
            )}

            {!isSending && (
              <button
                type="button"
                className="pf-item__remove"
                aria-label={`移除 ${f.fileName}`}
                onClick={() => onRemove(f.id)}
              >
                <svg width="10" height="10" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3">
                  <line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>
                </svg>
              </button>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}
