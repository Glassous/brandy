const PROGRESS_KEY = 'brandy_preview_progress_v1';
const PREFS_KEY = 'brandy_preview_prefs_v1';
const MAX_ENTRIES = 120;

interface ProgressEntry {
  time: number;
  duration: number;
  updatedAt: number;
}

export interface PreviewPrefs {
  largeFileThresholdMb: number; // 0 = off, 10, 20, 50
  autoFloatOnClose: boolean;
  defaultVolume: number;
}

const DEFAULT_PREFS: PreviewPrefs = {
  largeFileThresholdMb: 20,
  autoFloatOnClose: true,
  defaultVolume: 0.9,
};

function safeReadJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    return { ...fallback, ...JSON.parse(raw) };
  } catch {
    return fallback;
  }
}

export function getPreviewPrefs(): PreviewPrefs {
  return safeReadJson(PREFS_KEY, DEFAULT_PREFS);
}

export function updatePreviewPrefs(patch: Partial<PreviewPrefs>): PreviewPrefs {
  const next = { ...getPreviewPrefs(), ...patch };
  try {
    localStorage.setItem(PREFS_KEY, JSON.stringify(next));
  } catch {
    // ignore storage quota errors
  }
  return next;
}

function readProgressMap(): Record<string, ProgressEntry> {
  try {
    const raw = localStorage.getItem(PROGRESS_KEY);
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

function writeProgressMap(map: Record<string, ProgressEntry>) {
  try {
    const keys = Object.keys(map);
    if (keys.length > MAX_ENTRIES) {
      const sorted = keys.sort((a, b) => (map[a].updatedAt || 0) - (map[b].updatedAt || 0));
      for (const k of sorted.slice(0, keys.length - MAX_ENTRIES)) {
        delete map[k];
      }
    }
    localStorage.setItem(PROGRESS_KEY, JSON.stringify(map));
  } catch {
    // ignore
  }
}

function normalizeMediaKey(key: string): string {
  // Strip transient query signatures if present so resume survives re-signed URLs when possible
  try {
    const u = new URL(key, window.location.origin);
    return `${u.origin}${u.pathname}`;
  } catch {
    return key;
  }
}

export function saveMediaProgress(mediaKey: string, time: number, duration: number) {
  if (!mediaKey || !Number.isFinite(time) || !Number.isFinite(duration) || duration <= 5) return;
  const k = normalizeMediaKey(mediaKey);
  const map = readProgressMap();
  // Clear finished entries so replay starts from 0
  if (time < 3 || time >= duration - 4) {
    if (k in map) {
      delete map[k];
      writeProgressMap(map);
    }
    return;
  }
  map[k] = { time, duration, updatedAt: Date.now() };
  writeProgressMap(map);
}

export function loadMediaProgress(mediaKey: string): number {
  if (!mediaKey) return 0;
  const k = normalizeMediaKey(mediaKey);
  const map = readProgressMap();
  const entry = map[k];
  if (!entry || !Number.isFinite(entry.time)) return 0;
  return entry.time;
}
