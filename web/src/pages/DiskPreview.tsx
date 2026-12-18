import '../styles/disk.css';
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
                <div style={{ color: 'var(--md-sys-color-on-surface-variant)', display: 'flex', alignItems: 'center', justifyContent: 'center', height: '100%', gap: '10px' }}>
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
                          style={{ padding: '4px 10px', fontSize: '11px', background: htmlMode === 'preview' ? 'var(--md-sys-color-surface-container-high)' : 'var(--md-sys-color-surface-container-lowest)' }}
                        >
                          网页预览
                        </button>
                        <button
                          className={`dp-btn ${htmlMode === 'code' ? 'active' : ''}`}
                          onClick={() => setHtmlMode('code')}
                          style={{ padding: '4px 10px', fontSize: '11px', background: htmlMode === 'code' ? 'var(--md-sys-color-surface-container-high)' : 'var(--md-sys-color-surface-container-lowest)' }}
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
                    <div style={{ height: '100%', width: '100%', overflow: 'auto', background: 'var(--md-sys-color-surface-container-lowest)', borderRadius: '8px', border: '1px solid var(--md-sys-color-outline-variant)' }}>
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
