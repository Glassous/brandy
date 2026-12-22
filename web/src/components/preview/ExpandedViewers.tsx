import { useEffect, useMemo, useState } from 'react';
import {
  Archive,
  BookOpen,
  Calendar,
  Download,
  ExternalLink,
  FileSpreadsheet,
  FileText,
  Music,
  Type,
  User,
} from 'lucide-react';
import type { PreviewItem, PreviewType } from './previewTypes';
import { formatBytes, getFileExtension, getPreviewTypeLabel } from './previewTypes';
import {
  CodeHighlight,
  CSVPreview,
  getPrismLanguage,
  MarkdownPreview,
} from '../../utils/previewHelper';

export function PdfPreviewViewer({ item }: { item: PreviewItem }) {
  return (
    <div className="bp-doc-shell" onClick={(e) => e.stopPropagation()}>
      <div className="bp-doc-toolbar">
        <span className="bp-doc-pill">PDF 文档</span>
        <div className="bp-doc-toolbar-right">
          <a
            href={item.url}
            target="_blank"
            rel="noopener noreferrer"
            className="bp-doc-btn"
          >
            <ExternalLink size={14} />
            <span>新标签页打开</span>
          </a>
          <a
            href={item.url}
            download={item.name}
            target="_blank"
            rel="noopener noreferrer"
            className="bp-doc-btn"
          >
            <Download size={14} />
            <span>下载</span>
          </a>
        </div>
      </div>
      <iframe
        src={`${item.url}#toolbar=1&navpanes=0`}
        title={item.name}
        className="bp-pdf-frame"
      />
    </div>
  );
}

export function FontPreviewViewer({ item }: { item: PreviewItem }) {
  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading');
  const [familyName, setFamilyName] = useState('');
  const [sampleSize, setSampleSize] = useState(32);
  const [sampleText, setSampleText] = useState(
    '永言不渝，天地同辉 · The quick brown fox jumps over the lazy dog 0123456789'
  );

  useEffect(() => {
    let cancelled = false;
    const fam = `brandy-preview-font-${Date.now()}`;
    setStatus('loading');
    const face = new FontFace(fam, `url("${item.url}")`);
    face
      .load()
      .then((loaded) => {
        if (cancelled) return;
        document.fonts.add(loaded);
        setFamilyName(fam);
        setStatus('ready');
      })
      .catch(() => {
        if (!cancelled) setStatus('error');
      });
    return () => {
      cancelled = true;
    };
  }, [item.url]);

  return (
    <div className="bp-doc-shell bp-font-shell" onClick={(e) => e.stopPropagation()}>
      <div className="bp-doc-toolbar">
        <span className="bp-doc-pill">
          <Type size={13} />
          <span>{getFileExtension(item.name).toUpperCase()} 字体预览</span>
        </span>
        <div className="bp-doc-toolbar-right">
          <label className="bp-font-size-ctl">
            <span>字号 {sampleSize}px</span>
            <input
              type="range"
              min={14}
              max={72}
              value={sampleSize}
              onChange={(e) => setSampleSize(Number(e.target.value))}
            />
          </label>
        </div>
      </div>

      <div className="bp-font-body">
        {status === 'loading' && <div className="bp-viewer-status">正在加载字体文件…</div>}
        {status === 'error' && (
          <div className="bp-viewer-status is-error">无法加载该字体（可能受跨域限制），可下载后查看。</div>
        )}
        {status === 'ready' && (
          <>
            <textarea
              className="bp-font-input"
              value={sampleText}
              onChange={(e) => setSampleText(e.target.value)}
              style={{ fontFamily: `"${familyName}", sans-serif`, fontSize: `${sampleSize}px` }}
            />
            <div className="bp-font-waterfall" style={{ fontFamily: `"${familyName}", sans-serif` }}>
              {[14, 18, 24, 32, 44].map((sz) => (
                <div key={sz} className="bp-font-row">
                  <span className="bp-font-px">{sz}</span>
                  <span style={{ fontSize: sz }}>
                    ABCDEFGHIJKLMNOPQRSTUVWXYZ abcdefghijklmnopqrstuvwxyz 0123456789
                  </span>
                </div>
              ))}
            </div>
          </>
        )}
      </div>
    </div>
  );
}

interface ParsedEvent {
  summary: string;
  dtstart: string;
  dtend: string;
  location: string;
  description: string;
}

function parseIcs(text: string): ParsedEvent[] {
  const unfolded = text.replace(/\r?\n[ \t]/g, '');
  const blocks = unfolded.split('BEGIN:VEVENT').slice(1);
  return blocks.map((b) => {
    const get = (key: string) => {
      const m = b.match(new RegExp(`^${key}(?:;[^:]*)?:(.*)$`, 'mi'));
      return m ? m[1].trim().replace(/\\n/g, '\n').replace(/\\,/g, ',') : '';
    };
    return {
      summary: get('SUMMARY') || '未命名日程',
      dtstart: get('DTSTART'),
      dtend: get('DTEND'),
      location: get('LOCATION'),
      description: get('DESCRIPTION'),
    };
  });
}

function formatIcsDate(raw: string): string {
  if (!raw) return '';
  const m = raw.match(/^(\d{4})(\d{2})(\d{2})(?:T(\d{2})(\d{2}))?/);
  if (!m) return raw;
  return m[4] ? `${m[1]}-${m[2]}-${m[3]} ${m[4]}:${m[5]}` : `${m[1]}-${m[2]}-${m[3]}`;
}

function CalendarViewer({ content }: { content: string }) {
  const events = useMemo(() => parseIcs(content), [content]);
  if (events.length === 0) {
    return <CodeHighlight code={content} language="text" />;
  }
  return (
    <div className="bp-struct-list">
      {events.map((ev, idx) => (
        <div key={idx} className="bp-struct-card">
          <div className="bp-struct-head">
            <Calendar size={18} />
            <strong>{ev.summary}</strong>
          </div>
          <div className="bp-struct-meta">
            <span>开始：{formatIcsDate(ev.dtstart) || '未指定'}</span>
            {ev.dtend && <span>结束：{formatIcsDate(ev.dtend)}</span>}
            {ev.location && <span>地点：{ev.location}</span>}
          </div>
          {ev.description && <p className="bp-struct-desc">{ev.description}</p>}
        </div>
      ))}
    </div>
  );
}

interface ParsedContact {
  name: string;
  phones: string[];
  emails: string[];
  org: string;
}

function parseVcf(text: string): ParsedContact[] {
  const blocks = text.split(/BEGIN:VCARD/i).slice(1);
  return blocks.map((b) => {
    const fn = b.match(/^FN(?:;[^:]*)?:(.*)$/mi)?.[1]?.trim() || '未知联系人';
    const org = b.match(/^ORG(?:;[^:]*)?:(.*)$/mi)?.[1]?.trim() || '';
    const phones = Array.from(b.matchAll(/^TEL(?:;[^:]*)?:(.*)$/gmi)).map((m) => m[1].trim());
    const emails = Array.from(b.matchAll(/^EMAIL(?:;[^:]*)?:(.*)$/gmi)).map((m) => m[1].trim());
    return { name: fn, org, phones, emails };
  });
}

function ContactViewer({ content }: { content: string }) {
  const contacts = useMemo(() => parseVcf(content), [content]);
  if (contacts.length === 0) {
    return <CodeHighlight code={content} language="text" />;
  }
  return (
    <div className="bp-struct-list">
      {contacts.map((c, idx) => (
        <div key={idx} className="bp-struct-card">
          <div className="bp-struct-head">
            <User size={18} />
            <strong>{c.name}</strong>
          </div>
          {c.org && <div className="bp-struct-meta"><span>组织：{c.org}</span></div>}
          {c.phones.length > 0 && (
            <div className="bp-struct-meta">
              {c.phones.map((p, i) => <span key={i}>电话：{p}</span>)}
            </div>
          )}
          {c.emails.length > 0 && (
            <div className="bp-struct-meta">
              {c.emails.map((m, i) => <span key={i}>邮箱：{m}</span>)}
            </div>
          )}
        </div>
      ))}
    </div>
  );
}

function LyricsViewer({ content }: { content: string }) {
  const lines = useMemo(() => {
    return content
      .split(/\r?\n/)
      .map((line) => {
        const m = line.match(/^\[(\d{1,2}:\d{2}(?:\.\d{1,3})?)\](.*)$/);
        if (m) return { time: m[1], text: m[2].trim() };
        return { time: '', text: line.trim() };
      })
      .filter((l) => l.text);
  }, [content]);

  return (
    <div className="bp-lrc-list">
      <div className="bp-lrc-header">
        <Music size={15} />
        <span>歌词内容</span>
      </div>
      {lines.map((l, idx) => (
        <div key={idx} className="bp-lrc-line">
          {l.time && <span className="bp-lrc-time">{l.time}</span>}
          <span className="bp-lrc-text">{l.text}</span>
        </div>
      ))}
    </div>
  );
}

export function TextBasedPreviewViewer({
  item,
  type,
}: {
  item: PreviewItem;
  type: PreviewType;
}) {
  const [content, setContent] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [htmlMode, setHtmlMode] = useState<'preview' | 'code'>('preview');
  const [mdMode, setMdMode] = useState<'preview' | 'code'>('preview');
  const ext = useMemo(() => getFileExtension(item.name), [item.name]);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError(null);
    setContent(null);
    fetch(item.url, { signal: controller.signal })
      .then((res) => {
        if (!res.ok) throw new Error('无法读取文件内容');
        return res.text();
      })
      .then((txt) => {
        setContent(txt);
        setLoading(false);
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return;
        setError(err?.message || '加载文本失败');
        setLoading(false);
      });
    return () => controller.abort();
  }, [item.url]);

  return (
    <div className="bp-doc-shell" onClick={(e) => e.stopPropagation()}>
      <div className="bp-doc-toolbar">
        <span className="bp-doc-pill">{getPreviewTypeLabel(type, item.name)}</span>
        <div className="bp-doc-toolbar-right">
          {type === 'html' && (
            <div className="bp-seg-group">
              <button
                type="button"
                className={htmlMode === 'preview' ? 'is-active' : ''}
                onClick={() => setHtmlMode('preview')}
              >
                网页预览
              </button>
              <button
                type="button"
                className={htmlMode === 'code' ? 'is-active' : ''}
                onClick={() => setHtmlMode('code')}
              >
                源码
              </button>
            </div>
          )}
          {type === 'markdown' && (
            <div className="bp-seg-group">
              <button
                type="button"
                className={mdMode === 'preview' ? 'is-active' : ''}
                onClick={() => setMdMode('preview')}
              >
                渲染
              </button>
              <button
                type="button"
                className={mdMode === 'code' ? 'is-active' : ''}
                onClick={() => setMdMode('code')}
              >
                源码
              </button>
            </div>
          )}
          <a
            href={item.url}
            download={item.name}
            target="_blank"
            rel="noopener noreferrer"
            className="bp-doc-btn"
          >
            <Download size={14} />
            <span>下载</span>
          </a>
        </div>
      </div>

      <div className="bp-doc-content">
        {loading && <div className="bp-viewer-status">正在加载内容…</div>}
        {error && <div className="bp-viewer-status is-error">{error}</div>}
        {!loading && !error && content !== null && (
          <>
            {type === 'html' && (
              htmlMode === 'preview' ? (
                <iframe
                  sandbox=""
                  srcDoc={content}
                  title={item.name}
                  className="bp-html-frame"
                />
              ) : (
                <CodeHighlight code={content} language="markup" />
              )
            )}
            {type === 'markdown' && (
              mdMode === 'preview' ? (
                <div className="bp-md-wrap">
                  <MarkdownPreview content={content} />
                </div>
              ) : (
                <CodeHighlight code={content} language="markdown" />
              )
            )}
            {type === 'csv' && (
              <CSVPreview
                content={ext === 'tsv' ? content.replace(/\t/g, ',') : content}
              />
            )}
            {type === 'calendar' && <CalendarViewer content={content} />}
            {type === 'contact' && <ContactViewer content={content} />}
            {type === 'lyrics' && <LyricsViewer content={content} />}
            {(type === 'code' || type === 'text') && (
              <CodeHighlight code={content} language={getPrismLanguage(ext)} />
            )}
          </>
        )}
      </div>
    </div>
  );
}

export function GenericFileCard({
  item,
  type,
}: {
  item: PreviewItem;
  type: PreviewType;
}) {
  const Icon =
    type === 'archive'
      ? Archive
      : type === 'office'
        ? FileSpreadsheet
        : type === 'epub'
          ? BookOpen
          : FileText;

  const hint =
    type === 'archive'
      ? '压缩包暂不支持直接解压预览，可下载或用本地应用打开。'
      : type === 'office'
        ? 'Office 文档建议下载后使用本地应用或在线文档打开以获得完整排版。'
        : type === 'epub'
          ? 'EPUB 电子书可下载后使用阅读器打开。'
          : '该文件类型暂不支持在线预览，可下载或在新标签页中打开。';

  return (
    <div className="bp-file-card" onClick={(e) => e.stopPropagation()}>
      <div className="bp-file-card-icon">
        <Icon size={34} strokeWidth={1.6} />
      </div>
      <span className="bp-file-card-badge">{getPreviewTypeLabel(type, item.name)}</span>
      <h2 className="bp-file-card-name">{item.name}</h2>
      <p className="bp-file-card-size">{formatBytes(item.size)}</p>
      <p className="bp-file-card-hint">{hint}</p>
      <div className="bp-gate-actions">
        <a
          href={item.url}
          download={item.name}
          target="_blank"
          rel="noopener noreferrer"
          className="bp-gate-primary"
        >
          <Download size={16} />
          <span>下载文件</span>
        </a>
        <a
          href={item.url}
          target="_blank"
          rel="noopener noreferrer"
          className="bp-gate-secondary"
        >
          <ExternalLink size={16} />
          <span>新标签页打开</span>
        </a>
      </div>
    </div>
  );
}
