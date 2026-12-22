import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import { createPortal } from 'react-dom';
import gsap from 'gsap';
import { Flip } from 'gsap/Flip';
import {
  Check,
  ChevronLeft,
  ChevronRight,
  CloudUpload,
  Copy,
  Download,
  ExternalLink,
  Maximize2,
  Minimize2,
  RotateCw,
  SkipBack,
  SkipForward,
  X,
  ZoomIn,
  ZoomOut,
  Disc3,
} from 'lucide-react';
import {
  formatBytes,
  formatDuration,
  inferPreviewType,
  isContinuousMedia,
  isTextBasedType,
  isVisualFlipType,
  shouldGateLargeFile,
  type OpenPreviewOptions,
  type PreviewItem,
  type PreviewType,
} from './previewTypes';
import {
  getPreviewPrefs,
  loadMediaProgress,
  saveMediaProgress,
  updatePreviewPrefs,
} from './previewProgress';
import {
  extractAlbumPalette,
  getSeedPalette,
  paletteToCssVars,
  type AlbumPalette,
} from './albumTheme';
import {
  ExpressiveAudioPlayer,
  type MediaPlaybackState,
  type RepeatMode,
} from './ExpressiveAudioPlayer';
import { ImmersiveVideoHud, type VideoAspectMode } from './ImmersiveVideoPlayer';
import {
  FontPreviewViewer,
  GenericFileCard,
  PdfPreviewViewer,
  TextBasedPreviewViewer,
} from './ExpandedViewers';
import { LargeFileGateCard } from './LargeFileGateCard';
import { MiniEqualizerBars, MorphingPlayPauseIcon } from './VideoAnimatedIcons';
import './preview.css';

gsap.registerPlugin(Flip);

type ViewMode = 'closed' | 'fullscreen' | 'floating' | 'pill';

interface PreviewContextValue {
  openPreview: (opts: OpenPreviewOptions) => void;
  closePreview: () => void;
  minimizePreview: () => void;
  restorePreview: () => void;
  isOpen: boolean;
  mode: ViewMode;
  activeItem: PreviewItem | null;
}

const PreviewContext = createContext<PreviewContextValue>({
  openPreview: () => {},
  closePreview: () => {},
  minimizePreview: () => {},
  restorePreview: () => {},
  isOpen: false,
  mode: 'closed',
  activeItem: null,
});

export function usePreview() {
  return useContext(PreviewContext);
}

interface SourceSnapshot {
  left: number;
  top: number;
  width: number;
  height: number;
  borderRadius: string;
}

function captureRect(el: HTMLElement | null | undefined): SourceSnapshot | null {
  if (!el || !el.isConnected) return null;
  const r = el.getBoundingClientRect();
  if (r.width <= 0 || r.height <= 0) return null;
  // Ignore elements completely outside viewport
  if (r.bottom < 0 || r.top > window.innerHeight || r.right < 0 || r.left > window.innerWidth) {
    return null;
  }
  const cs = window.getComputedStyle(el);
  return {
    left: r.left,
    top: r.top,
    width: r.width,
    height: r.height,
    borderRadius: cs.borderRadius || '12px',
  };
}

function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
}

/** Converts basic SRT timestamp format to WebVTT */
function srtToVtt(srt: string): string {
  const cleaned = srt.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  if (/^WEBVTT/i.test(cleaned.trim())) return cleaned;
  return `WEBVTT\n\n${cleaned.replace(/(\d{2}:\d{2}:\d{2}),(\d{3})/g, '$1.$2')}`;
}

export function PreviewProvider({ children }: { children: React.ReactNode }) {
  const [items, setItems] = useState<PreviewItem[]>([]);
  const [index, setIndex] = useState(0);
  const [mode, setMode] = useState<ViewMode>('closed');
  const [palette, setPalette] = useState<AlbumPalette>(() => getSeedPalette('brandy'));
  const [thresholdMb, setThresholdMb] = useState(() => getPreviewPrefs().largeFileThresholdMb);
  const [gateBypassedIds, setGateBypassedIds] = useState<Set<string>>(() => new Set());
  const [copiedUrl, setCopiedUrl] = useState(false);
  const [savingCloud, setSavingCloud] = useState(false);
  const [savedUrls, setSavedUrls] = useState<Set<string>>(() => new Set());
  const [imgLoadedUrl, setImgLoadedUrl] = useState<string | null>(null);
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [rotation, setRotation] = useState(0);
  const [aspectMode, setAspectMode] = useState<VideoAspectMode>('contain');
  const [isNativeFullscreen, setIsNativeFullscreen] = useState(false);
  const [isPip, setIsPip] = useState(false);
  const [subtitleUrl, setSubtitleUrl] = useState<string | null>(null);
  const [subtitleName, setSubtitleName] = useState<string | null>(null);
  const [floatPos, setFloatPos] = useState<{ x: number; y: number } | null>(null);

  const [mediaState, setMediaState] = useState<MediaPlaybackState>({
    playing: false,
    buffering: false,
    currentTime: 0,
    duration: 0,
    bufferedEnd: 0,
    volume: getPreviewPrefs().defaultVolume,
    muted: false,
    playbackRate: 1,
    repeatMode: 'off',
    error: null,
  });

  // Callback refs from openPreview options
  const optsRef = useRef<OpenPreviewOptions | null>(null);
  const sourceElRef = useRef<HTMLElement | null>(null);
  const hiddenSourceRef = useRef<HTMLElement | null>(null);
  const pendingOpenSnapRef = useRef<SourceSnapshot | null>(null);
  const pendingFlipStateRef = useRef<Flip.FlipState | null>(null);
  const closingAnimRef = useRef(false);
  const activeTweenRef = useRef<gsap.core.Animation | null>(null);

  // DOM refs
  const overlayRef = useRef<HTMLDivElement>(null);
  const backdropRef = useRef<HTMLDivElement>(null);
  const topBarRef = useRef<HTMLDivElement>(null);
  const heroWrapRef = useRef<HTMLDivElement>(null);
  const mediaShellRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const audioRef = useRef<HTMLAudioElement>(null);
  const dragPanRef = useRef<{ startX: number; startY: number; origX: number; origY: number } | null>(null);
  const floatDragRef = useRef<{
    pointerId: number;
    startX: number;
    startY: number;
    origX: number;
    origY: number;
    moved: boolean;
  } | null>(null);
  const lastProgressSaveRef = useRef(0);

  const activeItem = items[index] ?? null;
  const activeType: PreviewType = useMemo(
    () => (activeItem ? activeItem.type ?? inferPreviewType(activeItem.name) : 'other'),
    [activeItem]
  );
  const isMedia = isContinuousMedia(activeType);
  const isGated = useMemo(() => {
    if (!activeItem || mode === 'closed') return false;
    if (gateBypassedIds.has(activeItem.id)) return false;
    return shouldGateLargeFile(activeItem, activeType, thresholdMb);
  }, [activeItem, activeType, gateBypassedIds, mode, thresholdMb]);

  const restoreHiddenSource = useCallback(() => {
    if (hiddenSourceRef.current) {
      hiddenSourceRef.current.style.visibility = '';
      hiddenSourceRef.current = null;
    }
  }, []);

  const hideSource = useCallback((el: HTMLElement | null) => {
    if (hiddenSourceRef.current && hiddenSourceRef.current !== el) {
      hiddenSourceRef.current.style.visibility = '';
      hiddenSourceRef.current = null;
    }
    if (el && el.isConnected) {
      el.style.visibility = 'hidden';
      hiddenSourceRef.current = el;
    }
  }, []);

  const getActiveMediaEl = useCallback((): HTMLMediaElement | null => {
    if (activeType === 'audio') return audioRef.current;
    if (activeType === 'video') return videoRef.current;
    return null;
  }, [activeType]);

  const stopAllMedia = useCallback(() => {
    if (audioRef.current) {
      audioRef.current.pause();
      audioRef.current.removeAttribute('src');
      audioRef.current.load();
    }
    if (videoRef.current) {
      videoRef.current.pause();
      videoRef.current.removeAttribute('src');
      videoRef.current.load();
    }
  }, []);

  // Reset image transform state when switching active item
  useEffect(() => {
    setZoom(1);
    setPan({ x: 0, y: 0 });
    setRotation(0);
    setCopiedUrl(false);
    setImgLoadedUrl(null);
    if (subtitleUrl) {
      URL.revokeObjectURL(subtitleUrl);
      setSubtitleUrl(null);
      setSubtitleName(null);
    }
  }, [activeItem?.id, activeItem?.url]);

  // Extract dynamic expressive palette for audio items
  useEffect(() => {
    if (!activeItem || activeType !== 'audio') return;
    let cancelled = false;
    setPalette(getSeedPalette(activeItem.name));
    extractAlbumPalette(activeItem.posterUrl, activeItem.name).then((p) => {
      if (!cancelled) setPalette(p);
    });
    return () => {
      cancelled = true;
    };
  }, [activeItem?.id, activeItem?.posterUrl, activeItem?.name, activeType]);

  // Load media element when active item changes (audio / video)
  useEffect(() => {
    if (mode === 'closed' || !activeItem || isGated) return;
    if (!isContinuousMedia(activeType)) {
      stopAllMedia();
      return;
    }

    const target = activeType === 'audio' ? audioRef.current : videoRef.current;
    const other = activeType === 'audio' ? videoRef.current : audioRef.current;
    if (other) {
      other.pause();
      other.removeAttribute('src');
    }
    if (!target) return;

    const currentSrc = target.getAttribute('src');
    if (currentSrc !== activeItem.url) {
      setMediaState((s) => ({
        ...s,
        playing: false,
        buffering: true,
        currentTime: 0,
        duration: 0,
        bufferedEnd: 0,
        error: null,
      }));
      target.src = activeItem.url;
      target.volume = mediaState.muted ? 0 : mediaState.volume;
      target.muted = mediaState.muted;
      target.playbackRate = mediaState.playbackRate;

      const resume = loadMediaProgress(activeItem.url);
      if (resume > 3) {
        const onMeta = () => {
          if (resume < (target.duration || Infinity) - 4) {
            target.currentTime = resume;
          }
          target.removeEventListener('loadedmetadata', onMeta);
        };
        target.addEventListener('loadedmetadata', onMeta);
      }

      target.play().catch(() => {
        // Autoplay may be blocked by browser policy; user can press play
      });
    }
  }, [activeItem?.url, activeType, isGated, mode, stopAllMedia]);

  // Attach listeners to active audio/video element
  useEffect(() => {
    if (mode === 'closed' || !activeItem || !isMedia) return;
    const el = activeType === 'audio' ? audioRef.current : videoRef.current;
    if (!el) return;

    const updateBuffered = () => {
      try {
        if (el.buffered.length > 0) {
          return el.buffered.end(el.buffered.length - 1);
        }
      } catch {
        // ignore
      }
      return 0;
    };

    const onPlay = () => setMediaState((s) => ({ ...s, playing: true, error: null }));
    const onPause = () => setMediaState((s) => ({ ...s, playing: false }));
    const onWaiting = () => setMediaState((s) => ({ ...s, buffering: true }));
    const onCanPlay = () => setMediaState((s) => ({ ...s, buffering: false }));
    const onLoadedMeta = () =>
      setMediaState((s) => ({
        ...s,
        duration: Number.isFinite(el.duration) ? el.duration : 0,
        buffering: false,
      }));
    const onTimeUpdate = () => {
      const t = el.currentTime || 0;
      const d = Number.isFinite(el.duration) ? el.duration : 0;
      setMediaState((s) => ({
        ...s,
        currentTime: t,
        duration: d,
        bufferedEnd: updateBuffered(),
      }));
      const now = Date.now();
      if (now - lastProgressSaveRef.current > 1500) {
        lastProgressSaveRef.current = now;
        saveMediaProgress(activeItem.url, t, d);
      }
    };
    const onVolume = () =>
      setMediaState((s) => ({ ...s, volume: el.volume, muted: el.muted }));
    const onRate = () =>
      setMediaState((s) => ({ ...s, playbackRate: el.playbackRate }));
    const onError = () =>
      setMediaState((s) => ({
        ...s,
        playing: false,
        buffering: false,
        error: '无法播放此媒体文件',
      }));
    const onEnded = () => {
      saveMediaProgress(activeItem.url, 0, el.duration || 0);
      setMediaState((s) => {
        if (s.repeatMode === 'one') {
          el.currentTime = 0;
          el.play().catch(() => {});
          return { ...s, currentTime: 0 };
        }
        if (index < items.length - 1) {
          setIndex((i) => i + 1);
          return s;
        }
        if (s.repeatMode === 'all' && items.length > 0) {
          setIndex(0);
          return s;
        }
        return { ...s, playing: false };
      });
    };

    el.addEventListener('play', onPlay);
    el.addEventListener('pause', onPause);
    el.addEventListener('waiting', onWaiting);
    el.addEventListener('canplay', onCanPlay);
    el.addEventListener('loadedmetadata', onLoadedMeta);
    el.addEventListener('timeupdate', onTimeUpdate);
    el.addEventListener('progress', onTimeUpdate);
    el.addEventListener('volumechange', onVolume);
    el.addEventListener('ratechange', onRate);
    el.addEventListener('error', onError);
    el.addEventListener('ended', onEnded);

    return () => {
      el.removeEventListener('play', onPlay);
      el.removeEventListener('pause', onPause);
      el.removeEventListener('waiting', onWaiting);
      el.removeEventListener('canplay', onCanPlay);
      el.removeEventListener('loadedmetadata', onLoadedMeta);
      el.removeEventListener('timeupdate', onTimeUpdate);
      el.removeEventListener('progress', onTimeUpdate);
      el.removeEventListener('volumechange', onVolume);
      el.removeEventListener('ratechange', onRate);
      el.removeEventListener('error', onError);
      el.removeEventListener('ended', onEnded);
    };
  }, [activeItem?.url, activeType, index, isMedia, items.length, mode]);

  // Listen to native fullscreen & PiP changes
  useEffect(() => {
    const onFsChange = () => setIsNativeFullscreen(Boolean(document.fullscreenElement));
    document.addEventListener('fullscreenchange', onFsChange);
    return () => document.removeEventListener('fullscreenchange', onFsChange);
  }, []);

  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    const onEnterPip = () => setIsPip(true);
    const onLeavePip = () => setIsPip(false);
    v.addEventListener('enterpictureinpicture', onEnterPip);
    v.addEventListener('leavepictureinpicture', onLeavePip);
    return () => {
      v.removeEventListener('enterpictureinpicture', onEnterPip);
      v.removeEventListener('leavepictureinpicture', onLeavePip);
    };
  }, [mode, activeType]);

  // OS MediaSession API integration
  useEffect(() => {
    if (!('mediaSession' in navigator) || !activeItem || !isMedia || mode === 'closed') return;
    const ms = navigator.mediaSession;
    try {
      ms.metadata = new MediaMetadata({
        title: activeItem.name,
        artist: activeItem.artist || 'Brandy',
        album: activeItem.album || '',
        artwork: activeItem.posterUrl ? [{ src: activeItem.posterUrl }] : [],
      });
      ms.playbackState = mediaState.playing ? 'playing' : 'paused';
      ms.setActionHandler('play', () => getActiveMediaEl()?.play().catch(() => {}));
      ms.setActionHandler('pause', () => getActiveMediaEl()?.pause());
      ms.setActionHandler('seekbackward', () => {
        const el = getActiveMediaEl();
        if (el) el.currentTime = Math.max(0, el.currentTime - 10);
      });
      ms.setActionHandler('seekforward', () => {
        const el = getActiveMediaEl();
        if (el) el.currentTime = Math.min(el.duration || Infinity, el.currentTime + 10);
      });
      ms.setActionHandler('previoustrack', index > 0 ? () => setIndex((i) => Math.max(0, i - 1)) : null);
      ms.setActionHandler(
        'nexttrack',
        index < items.length - 1 ? () => setIndex((i) => Math.min(items.length - 1, i + 1)) : null
      );
    } catch {
      // ignore unsupported handlers
    }
    return () => {
      try {
        ms.setActionHandler('play', null);
        ms.setActionHandler('pause', null);
        ms.setActionHandler('seekbackward', null);
        ms.setActionHandler('seekforward', null);
        ms.setActionHandler('previoustrack', null);
        ms.setActionHandler('nexttrack', null);
      } catch {
        // ignore
      }
    };
  }, [activeItem, getActiveMediaEl, index, isMedia, items.length, mediaState.playing, mode]);

  // ── TRUE GSAP Flip Open Animation (runs BEFORE paint in useLayoutEffect) ──
  useLayoutEffect(() => {
    if (mode !== 'fullscreen') return;

    // Case 1: Restoring from floating/pill → TRUE Flip on the SAME DOM node!
    if (pendingFlipStateRef.current && mediaShellRef.current) {
      const state = pendingFlipStateRef.current;
      pendingFlipStateRef.current = null;
      activeTweenRef.current?.kill();

      if (backdropRef.current) {
        gsap.fromTo(
          backdropRef.current,
          { autoAlpha: 0 },
          { autoAlpha: 1, duration: prefersReducedMotion() ? 0.01 : 0.28, ease: 'power2.out' }
        );
      }
      if (topBarRef.current) {
        gsap.fromTo(
          topBarRef.current,
          { autoAlpha: 0, y: -12 },
          { autoAlpha: 1, y: 0, duration: prefersReducedMotion() ? 0.01 : 0.28, delay: 0.08, ease: 'power3.out' }
        );
      }
      activeTweenRef.current = Flip.from(state, {
        duration: prefersReducedMotion() ? 0.01 : 0.42,
        ease: 'power3.inOut',
        absolute: true,
        clearProps: 'zIndex',
      });
      return;
    }

    // Case 2: Fresh open from source element → TRUE shared-element Flip flight!
    const snap = pendingOpenSnapRef.current;
    pendingOpenSnapRef.current = null;
    const hero = heroWrapRef.current;
    const backdrop = backdropRef.current;
    const topBar = topBarRef.current;
    if (!hero) return;

    activeTweenRef.current?.kill();

    if (prefersReducedMotion()) {
      hideSource(sourceElRef.current);
      if (backdrop) gsap.set(backdrop, { autoAlpha: 1 });
      if (topBar) gsap.set(topBar, { autoAlpha: 1, y: 0 });
      gsap.fromTo(hero, { autoAlpha: 0 }, { autoAlpha: 1, duration: 0.14 });
      return;
    }

    if (snap && isVisualFlipType(activeType)) {
      const dest = hero.getBoundingClientRect();
      if (dest.width > 0 && dest.height > 0) {
        const dx = snap.left + snap.width / 2 - (dest.left + dest.width / 2);
        const dy = snap.top + snap.height / 2 - (dest.top + dest.height / 2);
        const scaleX = Math.max(0.08, snap.width / dest.width);
        const scaleY = Math.max(0.08, snap.height / dest.height);

        // Hide original thumbnail synchronously BEFORE first paint → ZERO overlap!
        hideSource(sourceElRef.current);

        const tl = gsap.timeline();
        if (backdrop) {
          tl.fromTo(backdrop, { autoAlpha: 0 }, { autoAlpha: 1, duration: 0.3, ease: 'power2.out' }, 0);
        }
        if (topBar) {
          tl.fromTo(
            topBar,
            { autoAlpha: 0, y: -14 },
            { autoAlpha: 1, y: 0, duration: 0.3, ease: 'power3.out' },
            0.08
          );
        }
        tl.fromTo(
          hero,
          {
            x: dx,
            y: dy,
            scaleX,
            scaleY,
            borderRadius: snap.borderRadius,
            transformOrigin: 'center center',
            autoAlpha: 1,
          },
          {
            x: 0,
            y: 0,
            scaleX: 1,
            scaleY: 1,
            borderRadius: '14px',
            duration: 0.4,
            ease: 'power3.out',
            clearProps: 'x,y,scaleX,scaleY,transform,borderRadius',
          },
          0
        );
        activeTweenRef.current = tl;
        return;
      }
    }

    // Smooth expressive entrance for non-visual types (audio, docs, PDF, etc.)
    const tl = gsap.timeline();
    if (backdrop) {
      tl.fromTo(backdrop, { autoAlpha: 0 }, { autoAlpha: 1, duration: 0.24, ease: 'power2.out' }, 0);
    }
    if (topBar) {
      tl.fromTo(topBar, { autoAlpha: 0, y: -10 }, { autoAlpha: 1, y: 0, duration: 0.24, ease: 'power3.out' }, 0.04);
    }
    tl.fromTo(
      hero,
      { scale: 0.94, y: 18, autoAlpha: 0 },
      { scale: 1, y: 0, autoAlpha: 1, duration: 0.34, ease: 'power3.out', clearProps: 'transform' },
      0
    );
    activeTweenRef.current = tl;
  }, [mode, activeType, hideSource]);

  // ── TRUE GSAP Flip transition when morphing fullscreen ↔ floating ↔ pill ──
  useLayoutEffect(() => {
    if (mode !== 'floating' && mode !== 'pill') return;
    const state = pendingFlipStateRef.current;
    pendingFlipStateRef.current = null;
    if (!state || !mediaShellRef.current) return;

    activeTweenRef.current?.kill();
    activeTweenRef.current = Flip.from(state, {
      duration: prefersReducedMotion() ? 0.01 : 0.4,
      ease: 'power3.inOut',
      absolute: true,
      clearProps: 'zIndex',
    });
  }, [mode]);

  const finishClose = useCallback(() => {
    closingAnimRef.current = false;
    stopAllMedia();
    restoreHiddenSource();
    sourceElRef.current = null;
    pendingOpenSnapRef.current = null;
    pendingFlipStateRef.current = null;
    setFloatPos(null);
    setMode('closed');
    setItems([]);
  }, [restoreHiddenSource, stopAllMedia]);

  const closePreview = useCallback(() => {
    if (mode === 'closed' || closingAnimRef.current) return;

    // Exit native fullscreen first if active
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }

    // If floating or pill → quick clean scale/fade close
    if (mode === 'floating' || mode === 'pill') {
      const shell = mediaShellRef.current;
      if (!shell || prefersReducedMotion()) {
        finishClose();
        return;
      }
      closingAnimRef.current = true;
      activeTweenRef.current?.kill();
      activeTweenRef.current = gsap.to(shell, {
        scale: 0.86,
        y: 16,
        autoAlpha: 0,
        duration: 0.2,
        ease: 'power2.in',
        onComplete: finishClose,
      });
      return;
    }

    // Fullscreen close → TRUE reverse Flip back to source element if visible!
    const hero = heroWrapRef.current;
    const backdrop = backdropRef.current;
    const topBar = topBarRef.current;
    const targetSnap = isVisualFlipType(activeType) ? captureRect(sourceElRef.current) : null;

    if (!hero || prefersReducedMotion()) {
      finishClose();
      return;
    }

    closingAnimRef.current = true;
    activeTweenRef.current?.kill();
    const tl = gsap.timeline({ onComplete: finishClose });

    if (backdrop) tl.to(backdrop, { autoAlpha: 0, duration: 0.24, ease: 'power2.in' }, 0);
    if (topBar) tl.to(topBar, { autoAlpha: 0, y: -10, duration: 0.16, ease: 'power2.in' }, 0);

    if (targetSnap) {
      const cur = hero.getBoundingClientRect();
      const dx = targetSnap.left + targetSnap.width / 2 - (cur.left + cur.width / 2);
      const dy = targetSnap.top + targetSnap.height / 2 - (cur.top + cur.height / 2);
      const scaleX = Math.max(0.08, targetSnap.width / Math.max(1, cur.width));
      const scaleY = Math.max(0.08, targetSnap.height / Math.max(1, cur.height));
      tl.to(
        hero,
        {
          x: dx,
          y: dy,
          scaleX,
          scaleY,
          borderRadius: targetSnap.borderRadius,
          duration: 0.3,
          ease: 'power3.inOut',
        },
        0
      );
    } else {
      tl.to(hero, { scale: 0.93, y: 14, autoAlpha: 0, duration: 0.22, ease: 'power2.in' }, 0);
    }
    activeTweenRef.current = tl;
  }, [activeType, finishClose, mode]);

  const minimizePreview = useCallback(() => {
    if (!isMedia || mode !== 'fullscreen') {
      closePreview();
      return;
    }
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
    // Restore hidden thumbnail cleanly when shrinking to floating corner player
    restoreHiddenSource();
    if (mediaShellRef.current) {
      pendingFlipStateRef.current = Flip.getState(mediaShellRef.current, { props: 'borderRadius' });
    }
    setMode('floating');
  }, [closePreview, isMedia, mode, restoreHiddenSource]);

  const restorePreview = useCallback(() => {
    if (mode !== 'floating' && mode !== 'pill') return;
    if (mediaShellRef.current) {
      pendingFlipStateRef.current = Flip.getState(mediaShellRef.current, { props: 'borderRadius' });
    }
    setMode('fullscreen');
  }, [mode]);

  const toggleFloatCollapse = useCallback(() => {
    if (mode !== 'floating' && mode !== 'pill') return;
    if (mediaShellRef.current) {
      pendingFlipStateRef.current = Flip.getState(mediaShellRef.current, { props: 'borderRadius' });
    }
    setMode((m) => (m === 'floating' ? 'pill' : 'floating'));
  }, [mode]);

  const handleRequestClose = useCallback(() => {
    const autoFloat = getPreviewPrefs().autoFloatOnClose;
    if (mode === 'fullscreen' && isMedia && autoFloat) {
      minimizePreview();
      return;
    }
    closePreview();
  }, [closePreview, isMedia, minimizePreview, mode]);

  const openPreview = useCallback(
    (opts: OpenPreviewOptions) => {
      if (!opts.items || opts.items.length === 0) return;
      closingAnimRef.current = false;
      activeTweenRef.current?.kill();
      restoreHiddenSource();

      const clampedIdx = Math.max(0, Math.min(opts.index, opts.items.length - 1));
      optsRef.current = opts;
      sourceElRef.current = opts.sourceEl ?? null;
      pendingOpenSnapRef.current = captureRect(opts.sourceEl);
      pendingFlipStateRef.current = null;
      if (opts.savedUrls) setSavedUrls(new Set(opts.savedUrls));
      setFloatPos(null);
      setItems(opts.items);
      setIndex(clampedIdx);
      setMode('fullscreen');
    },
    [restoreHiddenSource]
  );

  // Keyboard shortcuts
  useEffect(() => {
    if (mode !== 'fullscreen') return;
    const onKey = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.isContentEditable)) {
        if (e.key === 'Escape') handleRequestClose();
        return;
      }
      if (e.key === 'Escape') {
        e.preventDefault();
        handleRequestClose();
      } else if (e.key === 'ArrowLeft') {
        if (isMedia && activeType === 'video') {
          const el = getActiveMediaEl();
          if (el) { e.preventDefault(); el.currentTime = Math.max(0, el.currentTime - 10); }
        } else if (index > 0) {
          setIndex((i) => i - 1);
        }
      } else if (e.key === 'ArrowRight') {
        if (isMedia && activeType === 'video') {
          const el = getActiveMediaEl();
          if (el) { e.preventDefault(); el.currentTime = Math.min(el.duration || Infinity, el.currentTime + 10); }
        } else if (index < items.length - 1) {
          setIndex((i) => i + 1);
        }
      } else if ((e.key === ' ' || e.key.toLowerCase() === 'k') && isMedia) {
        e.preventDefault();
        const el = getActiveMediaEl();
        if (el) { if (el.paused) el.play().catch(() => {}); else el.pause(); }
      } else if (e.key.toLowerCase() === 'm' && isMedia) {
        const el = getActiveMediaEl();
        if (el) el.muted = !el.muted;
      } else if (e.key.toLowerCase() === 'f' && activeType === 'video') {
        const el = mediaShellRef.current;
        if (!el) return;
        if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
        else el.requestFullscreen?.().catch(() => {});
      } else if (e.key.toLowerCase() === 'p' && activeType === 'video') {
        const v = videoRef.current;
        if (!v || !document.pictureInPictureEnabled) return;
        if (document.pictureInPictureElement) document.exitPictureInPicture().catch(() => {});
        else v.requestPictureInPicture?.().catch(() => {});
      } else if (e.key === 'ArrowUp' && isMedia) {
        const el = getActiveMediaEl();
        if (el) { e.preventDefault(); el.volume = Math.min(1, el.volume + 0.08); el.muted = false; }
      } else if (e.key === 'ArrowDown' && isMedia) {
        const el = getActiveMediaEl();
        if (el) { e.preventDefault(); el.volume = Math.max(0, el.volume - 0.08); }
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [activeType, getActiveMediaEl, handleRequestClose, index, isMedia, items.length, mode]);

  // Transport helpers
  const togglePlay = useCallback(() => {
    const el = getActiveMediaEl();
    if (!el) return;
    if (el.paused) el.play().catch(() => {});
    else el.pause();
  }, [getActiveMediaEl]);

  const seekTo = useCallback(
    (time: number) => {
      const el = getActiveMediaEl();
      if (!el || !Number.isFinite(time)) return;
      el.currentTime = Math.max(0, Math.min(el.duration || Infinity, time));
    },
    [getActiveMediaEl]
  );

  const seekRelative = useCallback(
    (delta: number) => {
      const el = getActiveMediaEl();
      if (!el) return;
      el.currentTime = Math.max(0, Math.min(el.duration || Infinity, el.currentTime + delta));
    },
    [getActiveMediaEl]
  );

  const setVolume = useCallback(
    (v: number) => {
      const clamped = Math.max(0, Math.min(1, v));
      updatePreviewPrefs({ defaultVolume: clamped });
      const el = getActiveMediaEl();
      if (el) {
        el.volume = clamped;
        if (clamped > 0 && el.muted) el.muted = false;
      }
      setMediaState((s) => ({ ...s, volume: clamped, muted: clamped === 0 ? s.muted : false }));
    },
    [getActiveMediaEl]
  );

  const toggleMute = useCallback(() => {
    const el = getActiveMediaEl();
    if (el) el.muted = !el.muted;
    else setMediaState((s) => ({ ...s, muted: !s.muted }));
  }, [getActiveMediaEl]);

  const setRate = useCallback(
    (r: number) => {
      const el = getActiveMediaEl();
      if (el) el.playbackRate = r;
      setMediaState((s) => ({ ...s, playbackRate: r }));
    },
    [getActiveMediaEl]
  );

  const cycleRepeat = useCallback(() => {
    setMediaState((s) => {
      const next: RepeatMode = s.repeatMode === 'off' ? 'all' : s.repeatMode === 'all' ? 'one' : 'off';
      return { ...s, repeatMode: next };
    });
  }, []);

  const cycleAspect = useCallback(() => {
    setAspectMode((m) => (m === 'contain' ? 'cover' : m === 'cover' ? 'fill' : 'contain'));
  }, []);

  const toggleNativeFullscreen = useCallback(() => {
    const el = mediaShellRef.current;
    if (!el) return;
    if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
    else el.requestFullscreen?.().catch(() => {});
  }, []);

  const togglePip = useCallback(() => {
    const v = videoRef.current;
    if (!v || !document.pictureInPictureEnabled) return;
    if (document.pictureInPictureElement) document.exitPictureInPicture().catch(() => {});
    else v.requestPictureInPicture?.().catch(() => {});
  }, []);

  const handleUploadSubtitle = useCallback(
    (file: File) => {
      const reader = new FileReader();
      reader.onload = () => {
        const text = String(reader.result || '');
        const vtt = srtToVtt(text);
        const blob = new Blob([vtt], { type: 'text/vtt' });
        if (subtitleUrl) URL.revokeObjectURL(subtitleUrl);
        setSubtitleUrl(URL.createObjectURL(blob));
        setSubtitleName(file.name);
      };
      reader.readAsText(file, 'utf-8');
    },
    [subtitleUrl]
  );

  const handleCopyUrl = useCallback(async () => {
    if (!activeItem) return;
    try {
      await navigator.clipboard.writeText(activeItem.url);
      setCopiedUrl(true);
      window.setTimeout(() => setCopiedUrl(false), 1800);
    } catch {
      // ignore
    }
  }, [activeItem]);

  const handleSaveCloud = useCallback(async () => {
    if (!activeItem || !optsRef.current?.onSaveToCloud || savingCloud) return;
    setSavingCloud(true);
    try {
      const ok = await optsRef.current.onSaveToCloud(activeItem);
      if (ok) {
        setSavedUrls((prev) => new Set([...prev, activeItem.url]));
      }
    } finally {
      setSavingCloud(false);
    }
  }, [activeItem, savingCloud]);

  // Floating window dragging with bounds clamp
  const onFloatPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (mode !== 'floating' && mode !== 'pill') return;
    if ((e.target as HTMLElement).closest('button, input, a')) return;
    const shell = mediaShellRef.current;
    if (!shell) return;
    const rect = shell.getBoundingClientRect();
    e.currentTarget.setPointerCapture(e.pointerId);
    floatDragRef.current = {
      pointerId: e.pointerId,
      startX: e.clientX,
      startY: e.clientY,
      origX: rect.left,
      origY: rect.top,
      moved: false,
    };
  };

  const onFloatPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const drag = floatDragRef.current;
    if (!drag || !mediaShellRef.current) return;
    const dx = e.clientX - drag.startX;
    const dy = e.clientY - drag.startY;
    if (Math.abs(dx) > 4 || Math.abs(dy) > 4) drag.moved = true;
    const w = mediaShellRef.current.offsetWidth;
    const h = mediaShellRef.current.offsetHeight;
    const x = Math.max(12, Math.min(window.innerWidth - w - 12, drag.origX + dx));
    const y = Math.max(12, Math.min(window.innerHeight - h - 12, drag.origY + dy));
    setFloatPos({ x, y });
  };

  const onFloatPointerUp = () => {
    floatDragRef.current = null;
  };

  const isSaved = activeItem ? savedUrls.has(activeItem.url) : false;
  const hasPrev = index > 0;
  const hasNext = index < items.length - 1;

  const ctxValue = useMemo<PreviewContextValue>(
    () => ({
      openPreview,
      closePreview,
      minimizePreview,
      restorePreview,
      isOpen: mode !== 'closed',
      mode,
      activeItem,
    }),
    [activeItem, closePreview, minimizePreview, mode, openPreview, restorePreview]
  );

  // Floating/pill inline positioning style
  const shellStyle: React.CSSProperties | undefined =
    (mode === 'floating' || mode === 'pill') && floatPos
      ? { left: floatPos.x, top: floatPos.y, right: 'auto', bottom: 'auto' }
      : undefined;

  return (
    <PreviewContext.Provider value={ctxValue}>
      {children}

      {/* Always-present hidden audio element so playback never resets across layout modes */}
      <audio ref={audioRef} preload="metadata" style={{ display: 'none' }} />

      {mode !== 'closed' && activeItem && createPortal(
        <div
          ref={overlayRef}
          className={`bp-overlay bp-mode-${mode}`}
          style={activeType === 'audio' ? paletteToCssVars(palette) : undefined}
        >
          {/* Fullscreen dim backdrop (only active in fullscreen mode) */}
          {mode === 'fullscreen' && (
            <div
              ref={backdropRef}
              className="bp-backdrop"
              onClick={handleRequestClose}
            />
          )}

          {/* Fullscreen Top Bar */}
          {mode === 'fullscreen' && (
            <header ref={topBarRef} className="bp-topbar" onClick={(e) => e.stopPropagation()}>
              <div className="bp-topbar-info">
                <span className="bp-topbar-name" title={activeItem.name}>{activeItem.name}</span>
                <span className="bp-topbar-meta">{formatBytes(activeItem.size)}</span>
              </div>

              <div className="bp-topbar-actions">
                {activeType === 'image' && (
                  <>
                    <button
                      type="button"
                      className="bp-top-icon"
                      onClick={() => setZoom((z) => Math.max(0.5, Number((z - 0.35).toFixed(2))))}
                      title="缩小"
                      aria-label="缩小"
                    >
                      <ZoomOut size={17} />
                    </button>
                    <span className="bp-zoom-label">{Math.round(zoom * 100)}%</span>
                    <button
                      type="button"
                      className="bp-top-icon"
                      onClick={() => setZoom((z) => Math.min(4, Number((z + 0.35).toFixed(2))))}
                      title="放大"
                      aria-label="放大"
                    >
                      <ZoomIn size={17} />
                    </button>
                    <button
                      type="button"
                      className="bp-top-icon"
                      onClick={() => setRotation((r) => r + 90)}
                      title="旋转 90°"
                      aria-label="旋转 90°"
                    >
                      <RotateCw size={16} />
                    </button>
                  </>
                )}

                {activeType === 'image' && optsRef.current?.onAddToStickers && (
                  <button
                    type="button"
                    className="bp-top-btn"
                    onClick={() => optsRef.current?.onAddToStickers?.(activeItem)}
                  >
                    <span>加表情</span>
                  </button>
                )}

                {optsRef.current?.onSaveToCloud && activeItem.cosKey && (
                  <button
                    type="button"
                    className={`bp-top-btn ${isSaved ? 'is-saved' : ''}`}
                    onClick={handleSaveCloud}
                    disabled={savingCloud || isSaved}
                  >
                    {isSaved ? <Check size={14} /> : <CloudUpload size={14} />}
                    <span>{isSaved ? '已转存' : savingCloud ? '转存中…' : '转存云盘'}</span>
                  </button>
                )}

                <button
                  type="button"
                  className="bp-top-icon"
                  onClick={handleCopyUrl}
                  title="复制链接"
                  aria-label="复制链接"
                >
                  {copiedUrl ? <Check size={16} /> : <Copy size={16} />}
                </button>

                <a
                  href={activeItem.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="bp-top-icon"
                  title="在新标签页中打开"
                  aria-label="在新标签页中打开"
                >
                  <ExternalLink size={16} />
                </a>

                <a
                  href={activeItem.url}
                  download={activeItem.name}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="bp-top-btn"
                >
                  <Download size={14} />
                  <span>下载</span>
                </a>

                {isMedia && (
                  <button
                    type="button"
                    className="bp-top-icon"
                    onClick={minimizePreview}
                    title="收起为悬浮播放器"
                    aria-label="收起为悬浮播放器"
                  >
                    <Minimize2 size={17} />
                  </button>
                )}

                <button
                  type="button"
                  className="bp-top-close"
                  onClick={closePreview}
                  title="关闭 (Esc)"
                  aria-label="关闭"
                >
                  <X size={18} />
                </button>
              </div>
            </header>
          )}

          {/* Fullscreen Prev / Next Nav Buttons */}
          {mode === 'fullscreen' && items.length > 1 && (
            <>
              <button
                type="button"
                className="bp-nav-arrow bp-nav-prev"
                disabled={!hasPrev}
                onClick={(e) => {
                  e.stopPropagation();
                  if (hasPrev) setIndex((i) => i - 1);
                }}
                aria-label="上一个"
              >
                <ChevronLeft size={26} />
              </button>
              <button
                type="button"
                className="bp-nav-arrow bp-nav-next"
                disabled={!hasNext}
                onClick={(e) => {
                  e.stopPropagation();
                  if (hasNext) setIndex((i) => i + 1);
                }}
                aria-label="下一个"
              >
                <ChevronRight size={26} />
              </button>
            </>
          )}

          {/* Main Stage (fullscreen) */}
          <div
            className={mode === 'fullscreen' ? 'bp-stage' : 'bp-stage-detached'}
            onClick={mode === 'fullscreen' ? handleRequestClose : undefined}
          >
            {/* Large-file Gate (shown in fullscreen before loading media/docs) */}
            {mode === 'fullscreen' && isGated && (
              <div ref={heroWrapRef} className="bp-hero-wrap">
                <LargeFileGateCard
                  item={activeItem}
                  type={activeType}
                  thresholdMb={thresholdMb}
                  onProceed={() =>
                    setGateBypassedIds((prev) => new Set([...prev, activeItem.id]))
                  }
                  onChangeThreshold={(mb) => {
                    setThresholdMb(mb);
                    updatePreviewPrefs({ largeFileThresholdMb: mb });
                  }}
                />
              </div>
            )}

            {/* IMAGE Viewer with zero-flicker thumbnail backing + zoom/pan */}
            {mode === 'fullscreen' && !isGated && activeType === 'image' && (
              <div
                ref={heroWrapRef}
                className="bp-hero-wrap bp-image-hero"
                onClick={(e) => e.stopPropagation()}
                onWheel={(e) => {
                  e.preventDefault();
                  const delta = e.deltaY < 0 ? 0.22 : -0.22;
                  setZoom((z) => {
                    const next = Math.max(0.5, Math.min(4, Number((z + delta).toFixed(2))));
                    if (next <= 1) setPan({ x: 0, y: 0 });
                    return next;
                  });
                }}
                onDoubleClick={() => {
                  if (zoom > 1.05) {
                    setZoom(1);
                    setPan({ x: 0, y: 0 });
                  } else {
                    setZoom(2.2);
                  }
                }}
                onPointerDown={(e) => {
                  if (zoom <= 1.05) return;
                  e.currentTarget.setPointerCapture(e.pointerId);
                  dragPanRef.current = {
                    startX: e.clientX,
                    startY: e.clientY,
                    origX: pan.x,
                    origY: pan.y,
                  };
                }}
                onPointerMove={(e) => {
                  const d = dragPanRef.current;
                  if (!d) return;
                  setPan({ x: d.origX + (e.clientX - d.startX), y: d.origY + (e.clientY - d.startY) });
                }}
                onPointerUp={() => { dragPanRef.current = null; }}
                onPointerCancel={() => { dragPanRef.current = null; }}
                style={{ cursor: zoom > 1.05 ? 'grab' : 'zoom-in' }}
              >
                <div
                  className="bp-img-transform"
                  style={{
                    transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom}) rotate(${rotation}deg)`,
                  }}
                >
                  {/* Instant frame-0 poster backing so Flip has zero white/black flicker */}
                  {activeItem.posterUrl && imgLoadedUrl !== activeItem.url && (
                    <img
                      src={activeItem.posterUrl}
                      alt=""
                      className="bp-img-poster"
                      draggable={false}
                    />
                  )}
                  <img
                    key={activeItem.url}
                    src={activeItem.url}
                    alt={activeItem.name}
                    className={`bp-img-full ${imgLoadedUrl === activeItem.url || !activeItem.posterUrl ? 'is-ready' : ''}`}
                    draggable={false}
                    onLoad={() => setImgLoadedUrl(activeItem.url)}
                  />
                </div>
              </div>
            )}

            {/* PERSISTENT MEDIA SHELL (Video + Audio) — literally the SAME DOM node morphing between fullscreen ↔ floating ↔ pill! */}
            {!isGated && isMedia && (
              <div
                ref={(node) => {
                  mediaShellRef.current = node;
                  if (mode === 'fullscreen') heroWrapRef.current = node;
                }}
                className={`bp-media-shell bp-shell-${mode} bp-kind-${activeType}`}
                style={shellStyle}
                onPointerDown={onFloatPointerDown}
                onPointerMove={onFloatPointerMove}
                onPointerUp={onFloatPointerUp}
                onPointerCancel={onFloatPointerUp}
                onClick={(e) => e.stopPropagation()}
              >
                {/* Live <video> element — NEVER unmounts across fullscreen/floating/pill */}
                {activeType === 'video' && (
                  <div className="bp-video-slot">
                    <video
                      ref={videoRef}
                      className={`bp-video-el fit-${aspectMode}`}
                      playsInline
                      preload="metadata"
                    >
                      {subtitleUrl && (
                        <track
                          kind="subtitles"
                          src={subtitleUrl}
                          srcLang="zh"
                          label={subtitleName || '外挂字幕'}
                          default
                        />
                      )}
                    </video>

                    {mode === 'fullscreen' && (
                      <ImmersiveVideoHud
                        item={activeItem}
                        state={mediaState}
                        aspectMode={aspectMode}
                        isFullscreen={isNativeFullscreen}
                        isPip={isPip}
                        videoEl={videoRef.current}
                        containerEl={mediaShellRef.current}
                        onTogglePlay={togglePlay}
                        onSeek={seekTo}
                        onSeekRelative={seekRelative}
                        onSetVolume={setVolume}
                        onToggleMute={toggleMute}
                        onSetRate={setRate}
                        onCycleAspect={cycleAspect}
                        onToggleFullscreen={toggleNativeFullscreen}
                        onTogglePip={togglePip}
                        onMinimize={minimizePreview}
                        onUploadSubtitle={handleUploadSubtitle}
                        subtitleName={subtitleName}
                      />
                    )}
                  </div>
                )}

                {/* Fullscreen Expressive Audio Player */}
                {activeType === 'audio' && mode === 'fullscreen' && (
                  <ExpressiveAudioPlayer
                    item={activeItem}
                    queue={items}
                    currentIndex={index}
                    state={mediaState}
                    palette={palette}
                    onTogglePlay={togglePlay}
                    onSeek={seekTo}
                    onSeekRelative={seekRelative}
                    onPrev={() => hasPrev && setIndex((i) => i - 1)}
                    onNext={() => hasNext && setIndex((i) => i + 1)}
                    onSelectIndex={(idx) => setIndex(idx)}
                    onSetVolume={setVolume}
                    onToggleMute={toggleMute}
                    onSetRate={setRate}
                    onCycleRepeat={cycleRepeat}
                    onMinimize={minimizePreview}
                  />
                )}

                {/* FLOATING EXPANDED MINI CARD (Audio & Video only, with explicit Close!) */}
                {mode === 'floating' && (
                  <div className="bp-float-card-chrome">
                    {activeType === 'audio' && (
                      <div className="bp-float-audio-head">
                        <div className={`bp-float-art ${mediaState.playing ? 'is-spinning' : ''}`}>
                          {activeItem.posterUrl ? (
                            <img src={activeItem.posterUrl} alt="" />
                          ) : (
                            <Disc3 size={24} />
                          )}
                        </div>
                        <div className="bp-float-text">
                          <span className="bp-float-title" title={activeItem.name}>{activeItem.name}</span>
                          <span className="bp-float-sub">
                            {formatDuration(mediaState.currentTime)} / {formatDuration(mediaState.duration)}
                          </span>
                        </div>
                      </div>
                    )}

                    {/* Mini progress strip */}
                    <div
                      className="bp-float-progress"
                      onClick={(e) => {
                        if (mediaState.duration <= 0) return;
                        const r = e.currentTarget.getBoundingClientRect();
                        seekTo(((e.clientX - r.left) / Math.max(1, r.width)) * mediaState.duration);
                      }}
                    >
                      <div
                        className="bp-float-progress-fill"
                        style={{
                          width: `${mediaState.duration > 0 ? (mediaState.currentTime / mediaState.duration) * 100 : 0}%`,
                        }}
                      />
                    </div>

                    <div className="bp-float-controls">
                      <button
                        type="button"
                        className="bp-float-btn"
                        disabled={!hasPrev}
                        onClick={() => hasPrev && setIndex((i) => i - 1)}
                        aria-label="上一个"
                      >
                        <SkipBack size={15} />
                      </button>
                      <button
                        type="button"
                        className="bp-float-btn is-primary"
                        onClick={togglePlay}
                        aria-label={mediaState.playing ? '暂停' : '播放'}
                      >
                        <MorphingPlayPauseIcon playing={mediaState.playing} size={18} />
                      </button>
                      <button
                        type="button"
                        className="bp-float-btn"
                        disabled={!hasNext}
                        onClick={() => hasNext && setIndex((i) => i + 1)}
                        aria-label="下一个"
                      >
                        <SkipForward size={15} />
                      </button>

                      <span className="bp-float-spacer" />

                      <button
                        type="button"
                        className="bp-float-btn"
                        onClick={toggleFloatCollapse}
                        title="折叠为胶囊"
                        aria-label="折叠"
                      >
                        <Minimize2 size={15} />
                      </button>
                      <button
                        type="button"
                        className="bp-float-btn"
                        onClick={restorePreview}
                        title="展开全屏预览"
                        aria-label="展开全屏"
                      >
                        <Maximize2 size={15} />
                      </button>
                      <button
                        type="button"
                        className="bp-float-btn is-close"
                        onClick={closePreview}
                        title="关闭"
                        aria-label="关闭悬浮播放器"
                      >
                        <X size={15} />
                      </button>
                    </div>
                  </div>
                )}

                {/* COLLAPSED PILL (Audio & Video only, with explicit Close!) */}
                {mode === 'pill' && (
                  <div className="bp-pill-bar">
                    <button
                      type="button"
                      className="bp-pill-main"
                      onClick={toggleFloatCollapse}
                      title="展开悬浮播放器"
                    >
                      <MiniEqualizerBars playing={mediaState.playing} size={14} />
                      <span className="bp-pill-title">{activeItem.name}</span>
                    </button>
                    <button
                      type="button"
                      className="bp-pill-btn"
                      onClick={togglePlay}
                      aria-label={mediaState.playing ? '暂停' : '播放'}
                    >
                      <MorphingPlayPauseIcon playing={mediaState.playing} size={16} />
                    </button>
                    <button
                      type="button"
                      className="bp-pill-btn"
                      onClick={restorePreview}
                      title="全屏"
                      aria-label="全屏"
                    >
                      <Maximize2 size={14} />
                    </button>
                    <button
                      type="button"
                      className="bp-pill-btn is-close"
                      onClick={closePreview}
                      title="关闭"
                      aria-label="关闭播放器"
                    >
                      <X size={14} />
                    </button>
                  </div>
                )}
              </div>
            )}

            {/* Expanded Format Viewers */}
            {mode === 'fullscreen' && !isGated && !isMedia && activeType !== 'image' && (
              <div ref={heroWrapRef} className="bp-hero-wrap bp-doc-hero">
                {activeType === 'pdf' && <PdfPreviewViewer item={activeItem} />}
                {activeType === 'font' && <FontPreviewViewer item={activeItem} />}
                {isTextBasedType(activeType) && (
                  <TextBasedPreviewViewer item={activeItem} type={activeType} />
                )}
                {activeType !== 'pdf' &&
                  activeType !== 'font' &&
                  !isTextBasedType(activeType) && (
                    <GenericFileCard item={activeItem} type={activeType} />
                  )}
              </div>
            )}
          </div>

          {/* Fullscreen Footer Dots / Counter */}
          {mode === 'fullscreen' && items.length > 1 && (
            <footer className="bp-footer" onClick={(e) => e.stopPropagation()}>
              {items.length <= 12 ? (
                <div className="bp-dots">
                  {items.map((it, i) => (
                    <button
                      key={it.id || i}
                      type="button"
                      className={`bp-dot ${i === index ? 'is-active' : ''}`}
                      onClick={() => setIndex(i)}
                      aria-label={`切换到第 ${i + 1} 项`}
                    />
                  ))}
                </div>
              ) : (
                <span className="bp-counter">
                  {index + 1} / {items.length}
                </span>
              )}
            </footer>
          )}
        </div>,
        document.body
      )}
    </PreviewContext.Provider>
  );
}
