import { Download, ExternalLink, ShieldAlert } from 'lucide-react';
import type { PreviewItem, PreviewType } from './previewTypes';
import { formatBytes, getPreviewTypeLabel } from './previewTypes';

interface LargeFileGateCardProps {
  item: PreviewItem;
  type: PreviewType;
  thresholdMb: number;
  onProceed: () => void;
  onChangeThreshold: (mb: number) => void;
}

const THRESHOLDS = [
  { value: 10, label: '10 MB' },
  { value: 20, label: '20 MB' },
  { value: 50, label: '50 MB' },
  { value: 0, label: '不提示' },
];

export function LargeFileGateCard({
  item,
  type,
  thresholdMb,
  onProceed,
  onChangeThreshold,
}: LargeFileGateCardProps) {
  return (
    <div className="bp-gate-card" onClick={(e) => e.stopPropagation()}>
      <div className="bp-gate-icon" aria-hidden="true">
        <ShieldAlert size={30} />
      </div>
      <div className="bp-gate-badge">{getPreviewTypeLabel(type, item.name)} · {formatBytes(item.size)}</div>
      <h2 className="bp-gate-title">大文件预览确认</h2>
      <p className="bp-gate-desc">
        该文件大小为 <strong>{formatBytes(item.size)}</strong>，超过当前提醒阈值（{thresholdMb} MB）。直接在线预览可能消耗较多流量或加载较慢。
      </p>

      <div className="bp-gate-file" title={item.name}>
        {item.name}
      </div>

      <div className="bp-gate-actions">
        <button type="button" className="bp-gate-primary" onClick={onProceed}>
          继续预览
        </button>
        <a
          href={item.url}
          download={item.name}
          target="_blank"
          rel="noopener noreferrer"
          className="bp-gate-secondary"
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

      <div className="bp-gate-threshold">
        <span>提醒阈值：</span>
        <div className="bp-gate-chips">
          {THRESHOLDS.map((t) => (
            <button
              key={t.value}
              type="button"
              className={thresholdMb === t.value ? 'is-active' : ''}
              onClick={() => onChangeThreshold(t.value)}
            >
              {t.label}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
