import { useEffect, useMemo, useCallback, useState } from 'react';
import type { DiskItem } from './DiskPage';
import {
  ArrowLeft, Download, X, FileAudio, File
} from 'lucide-react';
import {
  isTextFile,
  getFileExtension,
  getPrismLanguage,
  CodeHighlight,
  MarkdownPreview,
  CSVPreview
} from '../utils/previewHelper';

export interface DiskPreviewProps {
  file: DiskItem;
  fileList: DiskItem[];
  currentIndex: number;
  onClose: () => void;
  onChangeIndex: (index: number) => void;
}

function getFileType(name: string): 'image' | 'video' | 'audio' | 'other' {
  const ext = name.split('.').pop()?.toLowerCase();
  if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg', 'bmp'].includes(ext || '')) return 'image';
  if (['mp4', 'mkv', 'avi', 'mov', 'wmv', 'webm', 'flv'].includes(ext || '')) return 'video';
  if (['mp3', 'wav', 'flac', 'ogg', 'wma', 'aac'].includes(ext || '')) return 'audio';
  return 'other';
}

function formatBytes(bytes: number) {
  if (bytes === 0) return '0 B';
  const k = 1024;
  const sizes = ['B', 'KB', 'MB', 'GB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
}

export default function DiskPreview({ file, fileList, currentIndex, onClose, onChangeIndex }: DiskPreviewProps) {
  const fileType = useMemo(() => getFileType(file.name), [file.name]);
  const hasPrev = currentIndex > 0;
  const hasNext = currentIndex < fileList.length - 1;

  const [textContent, setTextContent] = useState<string | null>(null);
  const [loadingText, setLoadingText] = useState(false);
  const [textError, setTextError] = useState<string | null>(null);
  const [htmlMode, setHtmlMode] = useState<'preview' | 'code'>('preview');

  const isText = useMemo(() => isTextFile(file.name), [file.name]);
  const ext = useMemo(() => getFileExtension(file.name), [file.name]);

  useEffect(() => {
    if (!file.url || !isText) return;
    setLoadingText(true);
    setTextError(null);
    setTextContent(null);
    fetch(file.url)
      .then(res => {
        if (!res.ok) throw new Error('无法读取文件内容');
        return res.text();
      })
      .then(data => {
        setTextContent(data);
        setLoadingText(false);
      })
      .catch(err => {
        setTextError(err.message || '加载文本失败');
        setLoadingText(false);
      });
  }, [file.url, file.name, isText]);

  const prev = useCallback(() => { if (hasPrev) onChangeIndex(currentIndex - 1); }, [hasPrev, currentIndex, onChangeIndex]);
  const next = useCallback(() => { if (hasNext) onChangeIndex(currentIndex + 1); }, [hasNext, currentIndex, onChangeIndex]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
      else if (e.key === 'ArrowLeft') prev();
      else if (e.key === 'ArrowRight') next();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [prev, next, onClose]);

  return (
    <div className="disk-preview-root">
      <style>{`
        @keyframes spin { to { transform: rotate(360deg); } }
        .disk-preview-root {
          display: flex;
          flex-direction: column;
          height: 100%;
          width: 100%;
          background: var(--bg-paper);
        }
        .dp-bar {
          display: flex;
          align-items: center;
          height: 64px;
          padding: 0 16px;
          border-bottom: 1px solid var(--md-sys-color-outline-variant);
          gap: 12px;
          flex-shrink: 0;
          background: var(--md-sys-color-surface);
        }
        .dp-bar-back {
          display: inline-flex;
          align-items: center;
          gap: 6px;
          min-height: 40px;
          padding: 8px 16px;
          font: var(--md-sys-typescale-label-large);
          border: 1px solid var(--md-sys-color-outline);
          border-radius: var(--md-sys-shape-corner-full);
          background: transparent;
          color: var(--md-sys-color-primary);
          cursor: pointer;
          transition: background-color var(--md-sys-motion-effects);
          white-space: nowrap;
        }
        .dp-bar-back:hover {
          background: color-mix(in srgb, var(--md-sys-color-primary) 8%, transparent);
        }
        .dp-bar-info {
          display: flex;
          align-items: center;
          gap: 8px;
          flex: 1;
          min-width: 0;
          color: var(--md-sys-color-on-surface-variant);
        }
        .dp-bar-name {
          color: var(--md-sys-color-on-surface);
          font: var(--md-sys-typescale-title-medium);
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
        }
        .dp-bar-sep {
          color: var(--md-sys-color-outline);
          font-size: 12px;
        }
        .dp-bar-size {
          font: var(--md-sys-typescale-label-medium);
          white-space: nowrap;
          flex-shrink: 0;
        }
        .dp-bar-actions {
          display: flex;
          align-items: center;
          gap: 6px;
          flex-shrink: 0;
        }
        .dp-btn {
          display: inline-flex;
          align-items: center;
          gap: 6px;
          min-height: 40px;
          padding: 8px 16px;
          border-radius: var(--md-sys-shape-corner-full);
          font: var(--md-sys-typescale-label-large);
          cursor: pointer;
          border: none;
          background: var(--md-sys-color-surface-container-high);
          color: var(--md-sys-color-on-surface);
          transition: background-color var(--md-sys-motion-effects),
            transform var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-expressive-spatial-fast);
          white-space: nowrap;
          text-decoration: none;
          line-height: 1;
        }
        .dp-btn:hover { background: var(--md-sys-color-surface-container-highest); }
        .dp-btn:active { transform: scale(0.97); }
        .dp-btn-close {
          width: 40px; height: 40px;
          border-radius: var(--md-sys-shape-corner-full);
          border: none;
          background: var(--md-sys-color-surface-container-high);
          color: var(--md-sys-color-on-surface-variant);
          display: flex; align-items: center; justify-content: center;
          cursor: pointer;
          transition: background-color var(--md-sys-motion-effects),
            color var(--md-sys-motion-effects);
        }
        .dp-btn-close:hover { background: var(--md-sys-color-surface-container-highest); color: var(--md-sys-color-on-surface); }
        .dp-stage {
          flex: 1;
          display: flex;
          align-items: center;
          justify-content: center;
          position: relative;
          overflow: hidden;
          padding: 24px 80px;
          background: var(--md-sys-color-surface-container-low);
        }
        .dp-media-wrap {
          display: flex;
          align-items: center;
          justify-content: center;
          max-width: 100%;
          max-height: 100%;
        }
        .dp-img {
          max-width: 100%;
          max-height: calc(100vh - 250px);
          border-radius: var(--md-sys-shape-corner-medium);
          display: block;
          object-fit: contain;
          box-shadow: var(--md-sys-elevation-2);
        }
        .dp-video {
          max-width: 100%;
          max-height: calc(100vh - 250px);
          border-radius: var(--md-sys-shape-corner-medium);
          display: block;
          box-shadow: var(--md-sys-elevation-2);
        }
        .dp-audio-card {
          background: var(--md-sys-color-surface-container-lowest);
          border: 1px solid var(--md-sys-color-outline-variant);
          border-radius: var(--md-sys-shape-corner-extra-large);
          padding: 36px 48px;
          display: flex;
          flex-direction: column;
          align-items: center;
          gap: 16px;
          min-width: 320px;
          max-width: 440px;
        }
        .dp-audio-icon {
          width: 72px; height: 72px;
          border-radius: var(--md-sys-shape-corner-large);
          background: var(--md-sys-color-primary-container);
          display: flex; align-items: center; justify-content: center;
          color: var(--md-sys-color-on-primary-container);
        }
        .dp-card-name {
          font: var(--md-sys-typescale-title-medium);
          color: var(--md-sys-color-on-surface);
          text-align: center;
          word-break: break-all;
          max-width: 100%;
        }
        .dp-card-size {
          font: var(--md-sys-typescale-body-small);
          color: var(--md-sys-color-on-surface-variant);
        }
        .dp-audio-player {
          width: 100%;
          margin-top: 4px;
        }
        .dp-other-card {
          background: var(--md-sys-color-surface-container-lowest);
          border: 1px solid var(--md-sys-color-outline-variant);
          border-radius: var(--md-sys-shape-corner-extra-large);
          padding: 40px 52px;
          display: flex;
          flex-direction: column;
          align-items: center;
          gap: 14px;
          min-width: 300px;
          max-width: 440px;
        }
        .dp-other-icon {
          width: 72px; height: 72px;
          border-radius: var(--md-sys-shape-corner-large);
          background: var(--md-sys-color-primary-container);
          display: flex; align-items: center; justify-content: center;
          color: var(--md-sys-color-on-primary-container);
        }
        .dp-nav {
          position: absolute;
          top: 50%;
          transform: translateY(-50%);
          width: 48px; height: 48px;
          border-radius: var(--md-sys-shape-corner-full);
          background: var(--md-sys-color-surface-container-high);
          border: none;
          color: var(--md-sys-color-on-surface);
          font-size: 20px;
          display: flex; align-items: center; justify-content: center;
          cursor: pointer;
          transition: background-color var(--md-sys-motion-effects),
            transform var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-expressive-spatial-fast);
          user-select: none;
          box-shadow: var(--md-sys-elevation-1);
        }
        .dp-nav:hover:not(:disabled) { background: var(--md-sys-color-surface-container-highest); }
        .dp-nav:active:not(:disabled) { transform: translateY(-50%) scale(0.92); }
        .dp-nav:disabled { opacity: 0.2; cursor: default; pointer-events: none; }
        .dp-nav-prev { left: 16px; }
        .dp-nav-next { right: 16px; }
        .dp-footer {
          height: 48px;
          display: flex;
          align-items: center;
          justify-content: center;
          flex-shrink: 0;
          border-top: 1px solid var(--md-sys-color-outline-variant);
          background: var(--md-sys-color-surface);
        }
        .dp-counter {
          color: var(--md-sys-color-on-surface-variant);
          font: var(--md-sys-typescale-label-medium);
          font-variant-numeric: tabular-nums;
        }
        @media (max-width: 1023px) {
          .dp-bar-back span { display: none; }
          .dp-btn span { display: none; }
        }
        @media (max-width: 768px) {
          .dp-stage { padding: 12px 44px; }
          .dp-bar { padding: 0 12px; gap: 8px; }
          .dp-bar-back { padding: 6px 8px; }
          .dp-nav { width: 32px; height: 32px; font-size: 16px; }
          .dp-nav-prev { left: 8px; }
          .dp-nav-next { right: 8px; }
          .dp-audio-card { padding: 24px 20px; min-width: 260px; }
          .dp-other-card { padding: 24px 20px; min-width: 240px; }
          .dp-bar-name { font-size: 13px; }
        }
      `}</style>

      {/* Top Bar */}
      <div className="dp-bar">
        <button className="dp-bar-back" onClick={onClose}>
          <ArrowLeft size={14} />
          返回文件列表
        </button>

        <div className="dp-bar-info">
          <span className="dp-bar-name" title={file.name}>{file.name}</span>
          <span className="dp-bar-sep">·</span>
          <span className="dp-bar-size">{formatBytes(file.size)}</span>
        </div>

        <div className="dp-bar-actions">
          {file.url && (
            <a href={file.url} download={file.name} target="_blank" rel="noopener noreferrer" className="dp-btn">
              <Download size={13} />
              <span>下载</span>
            </a>
          )}
          <button className="dp-btn-close" onClick={onClose} title="关闭 (Esc)">
            <X size={15} />
          </button>
        </div>
      </div>

      {/* Stage */}
      <div className="dp-stage">
        <button className="dp-nav dp-nav-prev" onClick={prev} disabled={!hasPrev}>‹</button>

        <div className="dp-media-wrap">
          {fileType === 'image' && (
            <img
              key={file.id}
              src={file.url}
              alt={file.name}
              className="dp-img"
            />
          )}
          {fileType === 'video' && (
            <video
              key={file.id}
              src={file.url}
              controls
              autoPlay
              className="dp-video"
            />
          )}
          {fileType === 'audio' && (
            <div className="dp-audio-card">
              <div className="dp-audio-icon">
                <FileAudio size={30} />
              </div>
              <span className="dp-card-name">{file.name}</span>
              <span className="dp-card-size">{formatBytes(file.size)}</span>
              <audio key={file.id} src={file.url} controls autoPlay className="dp-audio-player" />
            </div>
          )}
          {fileType === 'other' && isText && (
            <div style={{ width: '90vw', height: 'calc(100vh - 160px)', maxWidth: '1000px', display: 'flex', flexDirection: 'column' }}>
              {loadingText && (
                <div style={{ color: 'var(--text-secondary)', display: 'flex', alignItems: 'center', justifyContent: 'center', height: '100%', gap: '10px' }}>
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ animation: 'spin 1s linear infinite' }}>
                    <circle cx="12" cy="12" r="10" strokeDasharray="30 30" />
                  </svg>
                  <span>正在加载内容...</span>
                </div>
              )}
              {textError && (
                <div className="dp-other-card">
                  <p className="dp-card-name" style={{ color: '#ff6b6b' }}>{textError}</p>
                  <span className="dp-card-size">{formatBytes(file.size)}</span>
                </div>
              )}
              {!loadingText && !textError && textContent !== null && (
                <>
                  {(ext === 'html' || ext === 'htm') && (
                    <div style={{ display: 'flex', flexDirection: 'column', height: '100%', width: '100%' }}>
                      <div style={{ display: 'flex', gap: '8px', marginBottom: '10px', flexShrink: 0 }}>
                        <button
                          className={`dp-btn ${htmlMode === 'preview' ? 'active' : ''}`}
                          onClick={() => setHtmlMode('preview')}
                          style={{ padding: '4px 10px', fontSize: '11px', background: htmlMode === 'preview' ? 'var(--hover)' : 'var(--bg-card)' }}
                        >
                          网页预览
                        </button>
                        <button
                          className={`dp-btn ${htmlMode === 'code' ? 'active' : ''}`}
                          onClick={() => setHtmlMode('code')}
                          style={{ padding: '4px 10px', fontSize: '11px', background: htmlMode === 'code' ? 'var(--hover)' : 'var(--bg-card)' }}
                        >
                          HTML 源码
                        </button>
                      </div>
                      <div style={{ flex: 1, overflow: 'auto', minHeight: 0 }}>
                        {htmlMode === 'preview' ? (
                          <iframe
                            sandbox=""
                            srcDoc={textContent}
                            title="html-preview"
                            style={{ width: '100%', height: '100%', border: 'none', background: '#ffffff', borderRadius: '6px' }}
                          />
                        ) : (
                          <CodeHighlight code={textContent} language="markup" />
                        )}
                      </div>
                    </div>
                  )}
                  {ext === 'csv' && (
                    <div style={{ height: '100%', width: '100%', overflow: 'auto' }}>
                      <CSVPreview content={textContent} />
                    </div>
                  )}
                  {(ext === 'md' || ext === 'markdown') && (
                    <div style={{ height: '100%', width: '100%', overflow: 'auto', background: 'var(--bg-card)', borderRadius: '8px', border: '1px solid var(--border)' }}>
                      <MarkdownPreview content={textContent} />
                    </div>
                  )}
                  {ext !== 'html' && ext !== 'htm' && ext !== 'csv' && ext !== 'md' && ext !== 'markdown' && (
                    <div style={{ height: '100%', width: '100%', overflow: 'auto' }}>
                      <CodeHighlight code={textContent} language={getPrismLanguage(ext)} />
                    </div>
                  )}
                </>
              )}
            </div>
          )}
          {fileType === 'other' && !isText && (
            <div className="dp-other-card">
              <div className="dp-other-icon">
                <File size={30} />
              </div>
              <span className="dp-card-name">{file.name}</span>
              <span className="dp-card-size">{formatBytes(file.size)}</span>
              {file.url && (
                <a href={file.url} download={file.name} target="_blank" rel="noopener noreferrer" className="dp-btn" style={{ marginTop: '8px' }}>
                  <Download size={13} />
                  下载文件
                </a>
              )}
            </div>
          )}
        </div>

        <button className="dp-nav dp-nav-next" onClick={next} disabled={!hasNext}>›</button>
      </div>

      {/* Footer */}
      {fileList.length > 1 && (
        <div className="dp-footer">
          <span className="dp-counter">{currentIndex + 1} / {fileList.length}</span>
        </div>
      )}
    </div>
  );
}
