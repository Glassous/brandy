import React, { useMemo, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  ListMusic,
  Repeat,
  Repeat1,
  SkipBack,
  SkipForward,
  Sparkles,
  Disc3,
  Minimize2,
  X,
} from 'lucide-react';
import type { PreviewItem } from './previewTypes';
import { formatBytes, formatDuration, getFileExtension, isPossiblyUnsupportedCodec } from './previewTypes';
import { paletteToCssVars, type AlbumPalette } from './albumTheme';
import {
  ImpulseSeekIcon,
  MiniEqualizerBars,
  MorphingPlayPauseIcon,
  MorphingVolumeIcon,
} from './VideoAnimatedIcons';

export type RepeatMode = 'off' | 'all' | 'one';

export interface MediaPlaybackState {
  playing: boolean;
  buffering: boolean;
  currentTime: number;
  duration: number;
  bufferedEnd: number;
  volume: number;
  muted: boolean;
  playbackRate: number;
  repeatMode: RepeatMode;
  error: string | null;
}

export interface AudioPlayerProps {
  item: PreviewItem;
  queue: PreviewItem[];
  currentIndex: number;
  state: MediaPlaybackState;
  palette: AlbumPalette;
  onTogglePlay: () => void;
  onSeek: (time: number) => void;
  onSeekRelative: (delta: number) => void;
  onPrev: () => void;
  onNext: () => void;
  onSelectIndex: (idx: number) => void;
  onSetVolume: (v: number) => void;
  onToggleMute: () => void;
  onSetRate: (r: number) => void;
  onCycleRepeat: () => void;
  onMinimize?: () => void;
}

const RATES = [0.75, 1, 1.25, 1.5, 2];

/** Builds a smooth sinusoidal SVG wave path for the active M3E progress bar */
function buildWavePath(width: number, progress: number, amplitude: number): string {
  const clamped = Math.max(0, Math.min(1, progress));
  const endX = width * clamped;
  if (endX <= 1) return '';
  const midY = 10;
  if (amplitude <= 0.1) return `M 0 ${midY} L ${endX.toFixed(1)} ${midY}`;
  const step = 4;
  const freq = 0.22;
  let d = `M 0 ${midY}`;
  for (let x = step; x <= endX; x += step) {
    const y = midY + Math.sin(x * freq) * amplitude;
    d += ` L ${x.toFixed(1)} ${y.toFixed(1)}`;
  }
  const lastY = midY + Math.sin(endX * freq) * amplitude;
  d += ` L ${endX.toFixed(1)} ${lastY.toFixed(1)}`;
  return d;
}

export function ExpressiveAudioPlayer({
  item,
  queue,
  currentIndex,
  state,
  palette,
  onTogglePlay,
  onSeek,
  onSeekRelative,
  onPrev,
  onNext,
  onSelectIndex,
  onSetVolume,
  onToggleMute,
  onSetRate,
  onCycleRepeat,
  onMinimize,
}: AudioPlayerProps) {
  const [showDetails, setShowDetails] = useState(false);
  const [showQueue, setShowQueue] = useState(false);
  const [showRateMenu, setShowRateMenu] = useState(false);
  const [backPulse, setBackPulse] = useState(0);
  const [fwdPulse, setFwdPulse] = useState(0);
  const [scrubFraction, setScrubFraction] = useState<number | null>(null);
  const [hoverFraction, setHoverFraction] = useState<number | null>(null);
  const scrubRef = useRef<HTMLDivElement>(null);

  const ext = useMemo(() => getFileExtension(item.name).toUpperCase(), [item.name]);
  const maybeUnsupported = useMemo(() => isPossiblyUnsupportedCodec(item.name), [item.name]);

  const progress = state.duration > 0 ? (scrubFraction ?? state.currentTime / state.duration) : 0;
  const bufferedPct = state.duration > 0 ? Math.min(100, (state.bufferedEnd / state.duration) * 100) : 0;
  const displayTime = scrubFraction !== null ? scrubFraction * state.duration : state.currentTime;

  const waveWidth = 360;
  const wavePath = useMemo(
    () => buildWavePath(waveWidth, progress, state.playing ? 3.2 : 0),
    [progress, state.playing]
  );

  const audioQueue = useMemo(
    () => queue.map((q, idx) => ({ q, idx })),
    [queue]
  );

  const fractionFromPointer = (clientX: number): number => {
    const el = scrubRef.current;
    if (!el) return 0;
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0) return 0;
    return Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
  };

  const handleScrubDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (state.duration <= 0) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    const f = fractionFromPointer(e.clientX);
    setScrubFraction(f);
  };

  const handleScrubMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const f = fractionFromPointer(e.clientX);
    setHoverFraction(f);
    if (scrubFraction !== null) {
      setScrubFraction(f);
    }
  };

  const handleScrubUp = (e: React.PointerEvent<HTMLDivElement>) => {
    if (scrubFraction === null) return;
    const f = fractionFromPointer(e.clientX);
    setScrubFraction(null);
    if (state.duration > 0) {
      onSeek(f * state.duration);
    }
  };

  const displayTitle = useMemo(() => {
    const dot = item.name.lastIndexOf('.');
    return dot > 0 ? item.name.slice(0, dot) : item.name;
  }, [item.name]);

  const hasPrev = currentIndex > 0;
  const hasNext = currentIndex < queue.length - 1;

  return (
    <div
      className={`bp-audio-root ${state.playing ? 'is-playing' : 'is-paused'}`}
      style={paletteToCssVars(palette)}
      onClick={(e) => e.stopPropagation()}
    >
      {/* Drifting ambient glow backdrop */}
      <div className="bp-audio-ambient" aria-hidden="true">
        <span className="bp-glow bp-glow-1" />
        <span className="bp-glow bp-glow-2" />
        <span className="bp-glow bp-glow-3" />
      </div>

      {/* Main expressive card */}
      <div className="bp-audio-card">
        {/* Top subtle row */}
        <div className="bp-audio-top">
          <span className="bp-audio-badge">
            <MiniEqualizerBars playing={state.playing} size={13} color="var(--ap-primary)" />
            <span>{ext || 'AUDIO'}</span>
          </span>
          <div className="bp-audio-top-actions">
            <button
              type="button"
              className={`bp-icon-pill ${showDetails ? 'is-active' : ''}`}
              onClick={() => setShowDetails((v) => !v)}
              title={showDetails ? '切换封面' : '音频详情'}
              aria-label={showDetails ? '切换封面' : '音频详情'}
            >
              <Sparkles size={15} />
            </button>
            {queue.length > 1 && (
              <button
                type="button"
                className={`bp-icon-pill ${showQueue ? 'is-active' : ''}`}
                onClick={() => setShowQueue((v) => !v)}
                title="播放列表"
                aria-label="播放列表"
              >
                <ListMusic size={15} />
              </button>
            )}
            {onMinimize && (
              <button
                type="button"
                className="bp-icon-pill"
                onClick={onMinimize}
                title="收起为悬浮播放器"
                aria-label="收起为悬浮播放器"
              >
                <Minimize2 size={15} />
              </button>
            )}
          </div>
        </div>

        {/* Expressive Artwork Disc / Details Flip */}
        <div className="bp-audio-stage">
          <button
            type="button"
            className={`bp-disc-flip ${showDetails ? 'is-flipped' : ''}`}
            onClick={() => setShowDetails((v) => !v)}
            aria-label={showDetails ? '返回封面' : '查看音频信息'}
          >
            {/* Front: Cookie-like sculpted expressive vinyl disc */}
            <div className="bp-disc-face bp-disc-front">
              <div className={`bp-cookie-disc ${state.playing ? 'is-spinning' : ''}`}>
                {item.posterUrl ? (
                  <img src={item.posterUrl} alt={displayTitle} className="bp-disc-art" />
                ) : (
                  <div className="bp-disc-fallback">
                    <div className="bp-disc-rings" aria-hidden="true" />
                    <Disc3 size={68} strokeWidth={1.35} />
                  </div>
                )}
                <div className="bp-disc-hole" aria-hidden="true" />
              </div>
            </div>

            {/* Back: Details / Metadata / Visualizer */}
            <div className="bp-disc-face bp-disc-back">
              <div className="bp-detail-row">
                <span>文件名</span>
                <strong>{item.name}</strong>
              </div>
              <div className="bp-detail-row">
                <span>格式</span>
                <strong>{ext || '未知'}</strong>
              </div>
              <div className="bp-detail-row">
                <span>大小</span>
                <strong>{formatBytes(item.size)}</strong>
              </div>
              <div className="bp-detail-row">
                <span>时长</span>
                <strong>{formatDuration(state.duration)}</strong>
              </div>
              <div className="bp-detail-row">
                <span>倍速</span>
                <strong>{state.playbackRate}x</strong>
              </div>
              <div className="bp-visualizer" aria-hidden="true">
                {Array.from({ length: 18 }).map((_, i) => (
                  <span
                    key={i}
                    style={{
                      animationDelay: `${(i * 0.09) % 0.9}s`,
                      animationDuration: `${0.75 + (i % 5) * 0.14}s`,
                    }}
                  />
                ))}
              </div>
            </div>
          </button>
        </div>

        {/* Title & Subtitle */}
        <div className="bp-audio-meta">
          <h2 className="bp-audio-title" title={item.name}>{displayTitle}</h2>
          <p className="bp-audio-sub">
            {item.artist ? `${item.artist} · ` : ''}
            {formatBytes(item.size)}
            {state.buffering ? ' · 缓冲中…' : ''}
          </p>
          {state.error && (
            <p className="bp-audio-error">
              {state.error}
              {maybeUnsupported ? '（当前浏览器可能不支持该编码格式，可尝试下载后用本地播放器打开）' : ''}
            </p>
          )}
        </div>

        {/* Expressive Wavy Progress Scrubber */}
        <div className="bp-scrubber-wrap">
          <div
            ref={scrubRef}
            className="bp-wavy-scrub"
            role="slider"
            tabIndex={0}
            aria-label="播放进度"
            aria-valuemin={0}
            aria-valuemax={Math.round(state.duration)}
            aria-valuenow={Math.round(displayTime)}
            onPointerDown={handleScrubDown}
            onPointerMove={handleScrubMove}
            onPointerUp={handleScrubUp}
            onPointerCancel={() => setScrubFraction(null)}
            onPointerLeave={() => {
              setHoverFraction(null);
              if (scrubFraction === null) setHoverFraction(null);
            }}
            onKeyDown={(e) => {
              if (e.key === 'ArrowLeft') { e.preventDefault(); onSeekRelative(-5); }
              else if (e.key === 'ArrowRight') { e.preventDefault(); onSeekRelative(5); }
            }}
          >
            {/* Hover timestamp tooltip */}
            {hoverFraction !== null && state.duration > 0 && (
              <div
                className="bp-scrub-tooltip"
                style={{ left: `${hoverFraction * 100}%` }}
              >
                {formatDuration(hoverFraction * state.duration)}
              </div>
            )}

            {/* Background track + buffered */}
            <div className="bp-scrub-track">
              <div className="bp-scrub-buffered" style={{ width: `${bufferedPct}%` }} />
            </div>

            {/* Active wavy SVG track */}
            <svg
              className="bp-wave-svg"
              viewBox={`0 0 ${waveWidth} 20`}
              preserveAspectRatio="none"
              aria-hidden="true"
            >
              {wavePath && (
                <path
                  d={wavePath}
                  fill="none"
                  stroke="var(--ap-primary)"
                  strokeWidth="4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  className={state.playing ? 'bp-wave-animate' : ''}
                />
              )}
            </svg>

            {/* Expressive pill thumb */}
            <div
              className={`bp-scrub-thumb ${scrubFraction !== null ? 'is-dragging' : ''}`}
              style={{ left: `${progress * 100}%` }}
            />
          </div>

          <div className="bp-time-row">
            <span>{formatDuration(displayTime)}</span>
            <span>{formatDuration(state.duration)}</span>
          </div>
        </div>

        {/* Primary Transport Controls */}
        <div className="bp-transport">
          <button
            type="button"
            className="bp-ctl-btn"
            onClick={onPrev}
            disabled={!hasPrev}
            aria-label="上一首"
            title="上一首"
          >
            <SkipBack size={20} />
          </button>

          <button
            type="button"
            className="bp-ctl-btn"
            onClick={() => {
              setBackPulse((k) => k + 1);
              onSeekRelative(-10);
            }}
            aria-label="后退 10 秒"
            title="后退 10 秒"
          >
            <ImpulseSeekIcon direction="back" pulseKey={backPulse} size={22} />
          </button>

          <button
            type="button"
            className={`bp-play-hero ${state.playing ? 'is-playing' : ''}`}
            onClick={onTogglePlay}
            aria-label={state.playing ? '暂停' : '播放'}
          >
            {state.buffering ? (
              <span className="bp-btn-spinner" />
            ) : (
              <MorphingPlayPauseIcon playing={state.playing} size={32} />
            )}
          </button>

          <button
            type="button"
            className="bp-ctl-btn"
            onClick={() => {
              setFwdPulse((k) => k + 1);
              onSeekRelative(10);
            }}
            aria-label="快进 10 秒"
            title="快进 10 秒"
          >
            <ImpulseSeekIcon direction="forward" pulseKey={fwdPulse} size={22} />
          </button>

          <button
            type="button"
            className="bp-ctl-btn"
            onClick={onNext}
            disabled={!hasNext}
            aria-label="下一首"
            title="下一首"
          >
            <SkipForward size={20} />
          </button>
        </div>

        {/* M3E Floating Toolbar (Volume, Speed, Repeat) */}
        <div className="bp-audio-toolbar">
          <div className="bp-vol-group">
            <button
              type="button"
              className="bp-tool-btn"
              onClick={onToggleMute}
              aria-label={state.muted ? '取消静音' : '静音'}
            >
              <MorphingVolumeIcon muted={state.muted} volume={state.volume} size={18} />
            </button>
            <input
              type="range"
              min={0}
              max={1}
              step={0.02}
              value={state.muted ? 0 : state.volume}
              onChange={(e) => onSetVolume(parseFloat(e.target.value))}
              className="bp-vol-slider"
              aria-label="音量"
            />
          </div>

          <div className="bp-toolbar-right">
            <div className="bp-popover-anchor">
              <button
                type="button"
                className={`bp-tool-chip ${state.playbackRate !== 1 ? 'is-active' : ''}`}
                onClick={() => setShowRateMenu((v) => !v)}
                aria-label="播放倍速"
              >
                {state.playbackRate}x
              </button>
              {showRateMenu && (
                <div className="bp-rate-menu" role="menu">
                  {RATES.map((r) => (
                    <button
                      key={r}
                      type="button"
                      className={state.playbackRate === r ? 'is-selected' : ''}
                      onClick={() => {
                        onSetRate(r);
                        setShowRateMenu(false);
                      }}
                    >
                      {r}x
                    </button>
                  ))}
                </div>
              )}
            </div>

            <button
              type="button"
              className={`bp-tool-btn ${state.repeatMode !== 'off' ? 'is-active' : ''}`}
              onClick={onCycleRepeat}
              title={
                state.repeatMode === 'off'
                  ? '关闭循环'
                  : state.repeatMode === 'all'
                    ? '列表循环'
                    : '单曲循环'
              }
              aria-label="切换循环模式"
            >
              {state.repeatMode === 'one' ? <Repeat1 size={18} /> : <Repeat size={18} />}
            </button>
          </div>
        </div>
      </div>

      {/* Collapsible Queue Sheet */}
      {showQueue && (
        <div className="bp-queue-sheet" role="dialog" aria-label="播放列表">
          <div className="bp-queue-header">
            <span>播放列表 ({queue.length})</span>
            <button
              type="button"
              className="bp-icon-pill"
              onClick={() => setShowQueue(false)}
              aria-label="关闭列表"
            >
              <X size={15} />
            </button>
          </div>
          <div className="bp-queue-list">
            {audioQueue.map(({ q, idx }) => {
              const active = idx === currentIndex;
              return (
                <button
                  key={q.id || `${q.url}-${idx}`}
                  type="button"
                  className={`bp-queue-item ${active ? 'is-active' : ''}`}
                  onClick={() => {
                    onSelectIndex(idx);
                    setShowQueue(false);
                  }}
                >
                  <span className="bp-queue-idx">
                    {active ? <MiniEqualizerBars playing={state.playing} size={13} /> : idx + 1}
                  </span>
                  <span className="bp-queue-name" title={q.name}>{q.name}</span>
                  <span className="bp-queue-size">{formatBytes(q.size)}</span>
                </button>
              );
            })}
          </div>
        </div>
      )}

      {/* Prev / Next quick pills when screen is wide */}
      {queue.length > 1 && (
        <div className="bp-audio-nav-hint" aria-hidden="true">
          <ChevronLeft size={14} />
          <span>{currentIndex + 1} / {queue.length}</span>
          <ChevronRight size={14} />
        </div>
      )}
    </div>
  );
}
