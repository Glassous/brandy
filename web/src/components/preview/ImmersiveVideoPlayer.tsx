import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Minimize2, Subtitles } from 'lucide-react';
import type { PreviewItem } from './previewTypes';
import { formatDuration, isPossiblyUnsupportedCodec } from './previewTypes';
import type { MediaPlaybackState } from './ExpressiveAudioPlayer';
import {
  ImpulseSeekIcon,
  MorphingAspectIcon,
  MorphingFullscreenIcon,
  MorphingLockIcon,
  MorphingPipIcon,
  MorphingPlayPauseIcon,
  MorphingVolumeIcon,
} from './VideoAnimatedIcons';

export type VideoAspectMode = 'contain' | 'cover' | 'fill';

export interface ImmersiveVideoHudProps {
  item: PreviewItem;
  state: MediaPlaybackState;
  aspectMode: VideoAspectMode;
  isFullscreen: boolean;
  isPip: boolean;
  videoEl: HTMLVideoElement | null;
  containerEl: HTMLElement | null;
  onTogglePlay: () => void;
  onSeek: (time: number) => void;
  onSeekRelative: (delta: number) => void;
  onSetVolume: (v: number) => void;
  onToggleMute: () => void;
  onSetRate: (r: number) => void;
  onCycleAspect: () => void;
  onToggleFullscreen: () => void;
  onTogglePip: () => void;
  onMinimize?: () => void;
  onUploadSubtitle?: (file: File) => void;
  subtitleName?: string | null;
}

const RATES = [0.5, 0.75, 1, 1.25, 1.5, 2];

export function ImmersiveVideoHud({
  item,
  state,
  aspectMode,
  isFullscreen,
  isPip,
  onTogglePlay,
  onSeek,
  onSeekRelative,
  onSetVolume,
  onToggleMute,
  onSetRate,
  onCycleAspect,
  onToggleFullscreen,
  onTogglePip,
  onMinimize,
  onUploadSubtitle,
  subtitleName,
}: ImmersiveVideoHudProps) {
  const [hudVisible, setHudVisible] = useState(true);
  const [locked, setLocked] = useState(false);
  const [showRateMenu, setShowRateMenu] = useState(false);
  const [backPulse, setBackPulse] = useState(0);
  const [fwdPulse, setFwdPulse] = useState(0);
  const [seekRipple, setSeekRipple] = useState<{ side: 'left' | 'right'; key: number } | null>(null);
  const [boost2x, setBoost2x] = useState(false);
  const [scrubFraction, setScrubFraction] = useState<number | null>(null);
  const [hoverFraction, setHoverFraction] = useState<number | null>(null);

  const hideTimerRef = useRef<number | null>(null);
  const clickTimerRef = useRef<number | null>(null);
  const holdTimerRef = useRef<number | null>(null);
  const savedRateRef = useRef<number>(1);
  const scrubRef = useRef<HTMLDivElement>(null);
  const subInputRef = useRef<HTMLInputElement>(null);

  const maybeUnsupported = useMemo(() => isPossiblyUnsupportedCodec(item.name), [item.name]);

  const scheduleHide = useCallback(() => {
    if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    if (!state.playing || showRateMenu || scrubFraction !== null) return;
    hideTimerRef.current = window.setTimeout(() => {
      setHudVisible(false);
    }, 2600);
  }, [state.playing, showRateMenu, scrubFraction]);

  const revealHud = useCallback(() => {
    setHudVisible(true);
    scheduleHide();
  }, [scheduleHide]);

  useEffect(() => {
    if (!state.playing) {
      setHudVisible(true);
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    } else {
      scheduleHide();
    }
    return () => {
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    };
  }, [state.playing, scheduleHide]);

  useEffect(() => () => {
    if (clickTimerRef.current) window.clearTimeout(clickTimerRef.current);
    if (holdTimerRef.current) window.clearTimeout(holdTimerRef.current);
  }, []);

  const triggerSeek = useCallback(
    (delta: number) => {
      onSeekRelative(delta);
      if (delta < 0) {
        setBackPulse((k) => k + 1);
        setSeekRipple({ side: 'left', key: Date.now() });
      } else {
        setFwdPulse((k) => k + 1);
        setSeekRipple({ side: 'right', key: Date.now() });
      }
      window.setTimeout(() => {
        setSeekRipple((cur) => (cur && Date.now() - cur.key >= 520 ? null : cur));
      }, 560);
      revealHud();
    },
    [onSeekRelative, revealHud]
  );

  // Press-and-hold 2.0x boost
  const handleStagePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (locked || e.button !== 0) return;
    savedRateRef.current = state.playbackRate;
    if (holdTimerRef.current) window.clearTimeout(holdTimerRef.current);
    holdTimerRef.current = window.setTimeout(() => {
      setBoost2x(true);
      onSetRate(2);
    }, 280);
  };

  const endBoost = () => {
    if (holdTimerRef.current) {
      window.clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
    if (boost2x) {
      setBoost2x(false);
      onSetRate(savedRateRef.current || 1);
    }
  };

  // Single vs double-click on video surface
  const handleStageClick = (e: React.MouseEvent<HTMLDivElement>) => {
    e.stopPropagation();
    if (boost2x) return;
    if (locked) {
      revealHud();
      return;
    }
    const rect = e.currentTarget.getBoundingClientRect();
    const relX = (e.clientX - rect.left) / Math.max(1, rect.width);

    if (e.detail === 2) {
      if (clickTimerRef.current) {
        window.clearTimeout(clickTimerRef.current);
        clickTimerRef.current = null;
      }
      if (relX < 0.33) {
        triggerSeek(-10);
      } else if (relX > 0.67) {
        triggerSeek(10);
      } else {
        onToggleFullscreen();
      }
      return;
    }

    if (clickTimerRef.current) window.clearTimeout(clickTimerRef.current);
    clickTimerRef.current = window.setTimeout(() => {
      clickTimerRef.current = null;
      if (hudVisible && state.playing) {
        onTogglePlay();
      } else {
        revealHud();
      }
    }, 210);
  };

  const progress = state.duration > 0 ? (scrubFraction ?? state.currentTime / state.duration) : 0;
  const bufferedPct = state.duration > 0 ? Math.min(100, (state.bufferedEnd / state.duration) * 100) : 0;
  const displayTime = scrubFraction !== null ? scrubFraction * state.duration : state.currentTime;

  const fractionFromPointer = (clientX: number): number => {
    const el = scrubRef.current;
    if (!el) return 0;
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0) return 0;
    return Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
  };

  return (
    <div
      className={`bp-vid-hud-layer ${hudVisible ? 'is-visible' : 'is-hidden'} ${locked ? 'is-locked' : ''}`}
      onPointerMove={revealHud}
      onPointerDown={handleStagePointerDown}
      onPointerUp={endBoost}
      onPointerCancel={endBoost}
      onPointerLeave={endBoost}
      onClick={handleStageClick}
    >
      {/* Buffering indicator */}
      {state.buffering && !state.error && (
        <div className="bp-vid-spinner" aria-label="缓冲中">
          <span />
        </div>
      )}

      {/* Error overlay */}
      {state.error && (
        <div className="bp-vid-error" onClick={(e) => e.stopPropagation()}>
          <p>{state.error}</p>
          {maybeUnsupported && (
            <span>当前浏览器可能不支持该视频编码，建议下载后使用本地播放器打开。</span>
          )}
        </div>
      )}

      {/* 2.0x Hold-to-speed pill */}
      {boost2x && (
        <div className="bp-vid-boost-pill" aria-live="polite">
          <span className="bp-boost-dot" />
          <span>2.0x 倍速播放中</span>
        </div>
      )}

      {/* Double-tap ±10s impulse ripple overlays */}
      {seekRipple && (
        <div
          key={seekRipple.key}
          className={`bp-vid-ripple is-${seekRipple.side}`}
          aria-hidden="true"
        >
          <ImpulseSeekIcon
            direction={seekRipple.side === 'left' ? 'back' : 'forward'}
            pulseKey={seekRipple.key}
            size={30}
          />
          <span>{seekRipple.side === 'left' ? '-10s' : '+10s'}</span>
        </div>
      )}

      {/* Center play pulse when paused */}
      {!locked && !state.playing && !state.buffering && !state.error && (
        <button
          type="button"
          className="bp-vid-center-play"
          aria-label="播放"
          onClick={(e) => {
            e.stopPropagation();
            onTogglePlay();
          }}
        >
          <MorphingPlayPauseIcon playing={false} size={34} />
        </button>
      )}

      {/* Floating Lock toggle button */}
      <button
        type="button"
        className={`bp-vid-lock-btn ${hudVisible || locked ? 'is-shown' : ''}`}
        onClick={(e) => {
          e.stopPropagation();
          setLocked((v) => !v);
          revealHud();
        }}
        title={locked ? '解锁控制' : '锁定控制'}
        aria-label={locked ? '解锁控制' : '锁定控制'}
      >
        <MorphingLockIcon locked={locked} size={18} />
      </button>

      {/* Bottom control dock (hidden when locked) */}
      {!locked && (
        <div
          className="bp-vid-dock"
          onClick={(e) => e.stopPropagation()}
          onPointerDown={(e) => e.stopPropagation()}
        >
          {/* Timeline scrubber */}
          <div
            ref={scrubRef}
            className="bp-vid-scrub"
            role="slider"
            tabIndex={0}
            aria-label="视频进度"
            aria-valuemin={0}
            aria-valuemax={Math.round(state.duration)}
            aria-valuenow={Math.round(displayTime)}
            onPointerDown={(e) => {
              if (state.duration <= 0) return;
              e.currentTarget.setPointerCapture(e.pointerId);
              setScrubFraction(fractionFromPointer(e.clientX));
            }}
            onPointerMove={(e) => {
              const f = fractionFromPointer(e.clientX);
              setHoverFraction(f);
              if (scrubFraction !== null) setScrubFraction(f);
            }}
            onPointerUp={(e) => {
              if (scrubFraction === null) return;
              const f = fractionFromPointer(e.clientX);
              setScrubFraction(null);
              if (state.duration > 0) onSeek(f * state.duration);
            }}
            onPointerCancel={() => setScrubFraction(null)}
            onPointerLeave={() => setHoverFraction(null)}
            onKeyDown={(e) => {
              if (e.key === 'ArrowLeft') { e.preventDefault(); triggerSeek(-5); }
              else if (e.key === 'ArrowRight') { e.preventDefault(); triggerSeek(5); }
            }}
          >
            {hoverFraction !== null && state.duration > 0 && (
              <div className="bp-scrub-tooltip" style={{ left: `${hoverFraction * 100}%` }}>
                {formatDuration(hoverFraction * state.duration)}
              </div>
            )}
            <div className="bp-vid-rail">
              <div className="bp-vid-buffered" style={{ width: `${bufferedPct}%` }} />
              <div className="bp-vid-filled" style={{ width: `${progress * 100}%` }} />
            </div>
            <div
              className={`bp-vid-thumb ${scrubFraction !== null ? 'is-dragging' : ''}`}
              style={{ left: `${progress * 100}%` }}
            />
          </div>

          {/* Controls row */}
          <div className="bp-vid-controls">
            <div className="bp-vid-left">
              <button
                type="button"
                className="bp-vid-btn"
                onClick={onTogglePlay}
                aria-label={state.playing ? '暂停' : '播放'}
                title="播放/暂停 (Space)"
              >
                <MorphingPlayPauseIcon playing={state.playing} size={22} />
              </button>

              <button
                type="button"
                className="bp-vid-btn"
                onClick={() => triggerSeek(-10)}
                aria-label="后退 10 秒"
                title="后退 10 秒 (←)"
              >
                <ImpulseSeekIcon direction="back" pulseKey={backPulse} size={20} />
              </button>

              <button
                type="button"
                className="bp-vid-btn"
                onClick={() => triggerSeek(10)}
                aria-label="快进 10 秒"
                title="快进 10 秒 (→)"
              >
                <ImpulseSeekIcon direction="forward" pulseKey={fwdPulse} size={20} />
              </button>

              <div className="bp-vid-vol">
                <button
                  type="button"
                  className="bp-vid-btn"
                  onClick={onToggleMute}
                  aria-label={state.muted ? '取消静音' : '静音'}
                  title="静音 (M)"
                >
                  <MorphingVolumeIcon muted={state.muted} volume={state.volume} size={20} />
                </button>
                <input
                  type="range"
                  min={0}
                  max={1}
                  step={0.02}
                  value={state.muted ? 0 : state.volume}
                  onChange={(e) => onSetVolume(parseFloat(e.target.value))}
                  className="bp-vol-slider bp-vol-slider--dark"
                  aria-label="音量"
                />
              </div>

              <span className="bp-vid-time">
                {formatDuration(displayTime)}
                <span className="bp-vid-time-sep">/</span>
                {formatDuration(state.duration)}
              </span>
            </div>

            <div className="bp-vid-right">
              {onUploadSubtitle && (
                <>
                  <input
                    ref={subInputRef}
                    type="file"
                    accept=".srt,.vtt"
                    hidden
                    onChange={(e) => {
                      const f = e.target.files?.[0];
                      if (f) onUploadSubtitle(f);
                      e.target.value = '';
                    }}
                  />
                  <button
                    type="button"
                    className={`bp-vid-btn ${subtitleName ? 'is-active' : ''}`}
                    onClick={() => subInputRef.current?.click()}
                    title={subtitleName ? `字幕: ${subtitleName}` : '加载本地字幕 (.srt/.vtt)'}
                    aria-label="加载字幕"
                  >
                    <Subtitles size={18} />
                  </button>
                </>
              )}

              <div className="bp-popover-anchor">
                <button
                  type="button"
                  className={`bp-vid-chip ${state.playbackRate !== 1 ? 'is-active' : ''}`}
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
                className="bp-vid-btn"
                onClick={onCycleAspect}
                title={`画面比例: ${aspectMode === 'contain' ? '适应' : aspectMode === 'cover' ? '填充裁剪' : '拉伸'}`}
                aria-label="切换画面比例"
              >
                <MorphingAspectIcon mode={aspectMode} size={19} />
              </button>

              {document.pictureInPictureEnabled && (
                <button
                  type="button"
                  className={`bp-vid-btn ${isPip ? 'is-active' : ''}`}
                  onClick={onTogglePip}
                  title="画中画 (P)"
                  aria-label="画中画"
                >
                  <MorphingPipIcon active={isPip} size={19} />
                </button>
              )}

              {onMinimize && (
                <button
                  type="button"
                  className="bp-vid-btn"
                  onClick={onMinimize}
                  title="收起为悬浮播放器"
                  aria-label="收起为悬浮播放器"
                >
                  <Minimize2 size={18} />
                </button>
              )}

              <button
                type="button"
                className="bp-vid-btn"
                onClick={onToggleFullscreen}
                title="全屏 (F)"
                aria-label={isFullscreen ? '退出全屏' : '全屏'}
              >
                <MorphingFullscreenIcon fullscreen={isFullscreen} size={20} />
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
