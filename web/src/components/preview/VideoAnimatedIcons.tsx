import type { CSSProperties } from 'react';

interface IconProps {
  size?: number;
  className?: string;
  style?: CSSProperties;
}

/** Smoothly morphing Play ↔ Pause SVG icon (two-bar interpolation) */
export function MorphingPlayPauseIcon({
  playing,
  size = 24,
  className = '',
  style,
}: IconProps & { playing: boolean }) {
  // Both shapes share the exact same 2-path structure with 4 points each
  // so CSS `d` / transform transitions stay razor-sharp & silky smooth
  const leftClass = playing ? 'bicon-pp-bar bicon-pp-bar--pause-l' : 'bicon-pp-bar bicon-pp-bar--play-l';
  const rightClass = playing ? 'bicon-pp-bar bicon-pp-bar--pause-r' : 'bicon-pp-bar bicon-pp-bar--play-r';

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="currentColor"
      className={`bicon bicon-play-pause ${playing ? 'is-playing' : 'is-paused'} ${className}`}
      style={style}
      aria-hidden="true"
    >
      <path className={leftClass} d="M6 5h4v14H6z" />
      <path className={rightClass} d="M14 5h4v14h-4z" />
      <path className="bicon-pp-tri" d="M8 5.2v13.6L19 12z" />
    </svg>
  );
}

/** Volume icon with animated sound waves and diagonal mute strike */
export function MorphingVolumeIcon({
  muted,
  volume,
  size = 20,
  className = '',
}: IconProps & { muted: boolean; volume: number }) {
  const effective = muted ? 0 : volume;
  const showLow = effective > 0.01;
  const showHigh = effective > 0.52;

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`bicon bicon-volume ${className}`}
      aria-hidden="true"
    >
      <path d="M11 5L6 9H3v6h3l5 4V5z" fill="currentColor" stroke="currentColor" strokeWidth="1.2" />
      <path
        d="M15.54 8.46a5 5 0 0 1 0 7.07"
        className={`bicon-vol-wave ${showLow ? 'is-on' : ''}`}
      />
      <path
        d="M18.8 5.2a9.6 9.6 0 0 1 0 13.6"
        className={`bicon-vol-wave bicon-vol-wave--outer ${showHigh ? 'is-on' : ''}`}
      />
      <path
        d="M16 9l5 5M21 9l-5 5"
        className={`bicon-vol-mute ${!showLow ? 'is-on' : ''}`}
      />
    </svg>
  );
}

/** Fullscreen expand ↔ collapse corners morph */
export function MorphingFullscreenIcon({
  fullscreen,
  size = 20,
  className = '',
}: IconProps & { fullscreen: boolean }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`bicon bicon-fs ${fullscreen ? 'is-fs' : ''} ${className}`}
      aria-hidden="true"
    >
      <path className="bicon-fs-tl" d="M4 9V4h5" />
      <path className="bicon-fs-tr" d="M20 9V4h-5" />
      <path className="bicon-fs-bl" d="M4 15v5h5" />
      <path className="bicon-fs-br" d="M20 15v5h-5" />
    </svg>
  );
}

/** Picture-in-Picture icon with animated inner window */
export function MorphingPipIcon({
  active,
  size = 20,
  className = '',
}: IconProps & { active: boolean }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`bicon bicon-pip ${active ? 'is-active' : ''} ${className}`}
      aria-hidden="true"
    >
      <rect x="3" y="4" width="18" height="16" rx="2.5" />
      <rect
        className="bicon-pip-win"
        x="11"
        y="11"
        width="7.5"
        height="6"
        rx="1.2"
        fill="currentColor"
        stroke="none"
      />
    </svg>
  );
}

/** Lock / Unlock icon with animated shackle lift */
export function MorphingLockIcon({
  locked,
  size = 20,
  className = '',
}: IconProps & { locked: boolean }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`bicon bicon-lock ${locked ? 'is-locked' : ''} ${className}`}
      aria-hidden="true"
    >
      <rect x="5" y="11" width="14" height="10" rx="2.5" />
      <path className="bicon-lock-shackle" d="M8 11V7a4 4 0 0 1 8 0v4" />
      <circle cx="12" cy="16" r="1.1" fill="currentColor" stroke="none" />
    </svg>
  );
}

/** Aspect ratio mode icon (contain / cover / fill) */
export function MorphingAspectIcon({
  mode,
  size = 20,
  className = '',
}: IconProps & { mode: 'contain' | 'cover' | 'fill' }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`bicon bicon-aspect is-${mode} ${className}`}
      aria-hidden="true"
    >
      <rect x="3" y="5" width="18" height="14" rx="2.5" />
      <rect
        className="bicon-aspect-inner"
        x={mode === 'contain' ? '6.5' : mode === 'cover' ? '4.5' : '3'}
        y={mode === 'contain' ? '8' : mode === 'cover' ? '6.5' : '5'}
        width={mode === 'contain' ? '11' : mode === 'cover' ? '15' : '18'}
        height={mode === 'contain' ? '8' : mode === 'cover' ? '11' : '14'}
        rx="1"
        fill="currentColor"
        fillOpacity="0.28"
        stroke="currentColor"
        strokeWidth="1.4"
      />
    </svg>
  );
}

/** Impulse seek ±10s icon with triggerable rotation kick */
export function ImpulseSeekIcon({
  direction,
  pulseKey,
  seconds = 10,
  size = 22,
  className = '',
}: IconProps & { direction: 'back' | 'forward'; pulseKey: number; seconds?: number }) {
  const isForward = direction === 'forward';
  return (
    <svg
      key={pulseKey}
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`bicon bicon-seek ${pulseKey > 0 ? (isForward ? 'kick-fwd' : 'kick-back') : ''} ${className}`}
      aria-hidden="true"
    >
      {isForward ? (
        <>
          <path d="M21 12a9 9 0 1 1-2.64-6.36" />
          <polyline points="21 3 21 8.5 15.5 8.5" />
        </>
      ) : (
        <>
          <path d="M3 12a9 9 0 1 0 2.64-6.36" />
          <polyline points="3 3 3 8.5 8.5 8.5" />
        </>
      )}
      <text
        x="12"
        y="15.2"
        textAnchor="middle"
        fontSize="7.4"
        fontWeight="700"
        fill="currentColor"
        stroke="none"
        style={{ fontFamily: 'var(--md-sys-typeface-plain, system-ui)' }}
      >
        {seconds}
      </text>
    </svg>
  );
}

/** Animated 3-bar mini equalizer indicator */
export function MiniEqualizerBars({
  playing,
  color = 'currentColor',
  size = 16,
}: {
  playing: boolean;
  color?: string;
  size?: number;
}) {
  return (
    <span
      className={`bicon-eq ${playing ? 'is-playing' : ''}`}
      style={{ width: size, height: size, color }}
      aria-hidden="true"
    >
      <span />
      <span />
      <span />
    </span>
  );
}
