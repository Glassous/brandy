export interface AlbumPalette {
  hue: number;
  primary: string;
  onPrimary: string;
  primaryContainer: string;
  onPrimaryContainer: string;
  secondary: string;
  tertiary: string;
  surface: string;
  surfaceContainer: string;
  surfaceContainerHigh: string;
  onSurface: string;
  onSurfaceVariant: string;
  outline: string;
  glow1: string;
  glow2: string;
  glow3: string;
}

function hashString(str: string): number {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return Math.abs(h);
}

function hsl(h: number, s: number, l: number, a = 1): string {
  const hue = ((h % 360) + 360) % 360;
  return a < 1 ? `hsla(${hue}, ${s}%, ${l}%, ${a})` : `hsl(${hue}, ${s}%, ${l}%)`;
}

/** Expressive dark tonal palette from a seed hue (M3E-inspired) */
export function buildPaletteFromHue(seedHue: number): AlbumPalette {
  const h = ((seedHue % 360) + 360) % 360;
  const h2 = (h + 38) % 360;
  const h3 = (h + 215) % 360;

  return {
    hue: h,
    primary: hsl(h, 78, 76),
    onPrimary: hsl(h, 62, 16),
    primaryContainer: hsl(h, 48, 28),
    onPrimaryContainer: hsl(h, 88, 92),
    secondary: hsl(h2, 42, 74),
    tertiary: hsl(h3, 62, 76),
    surface: hsl(h, 24, 7),
    surfaceContainer: hsl(h, 22, 12),
    surfaceContainerHigh: hsl(h, 20, 17),
    onSurface: hsl(h, 16, 94),
    onSurfaceVariant: hsl(h, 16, 72),
    outline: hsl(h, 18, 30),
    glow1: hsl(h, 78, 52, 0.42),
    glow2: hsl(h2, 72, 48, 0.3),
    glow3: hsl(h3, 68, 54, 0.24),
  };
}

export function getSeedPalette(seedText: string): AlbumPalette {
  const curatedHues = [205, 258, 318, 16, 38, 152, 182, 285, 342, 128];
  const idx = hashString(seedText || 'brandy') % curatedHues.length;
  return buildPaletteFromHue(curatedHues[idx]);
}

function rgbToHsl(r: number, g: number, b: number): [number, number, number] {
  r /= 255;
  g /= 255;
  b /= 255;
  const max = Math.max(r, g, b);
  const min = Math.min(r, g, b);
  let h = 0;
  let s = 0;
  const l = (max + min) / 2;

  if (max !== min) {
    const d = max - min;
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    switch (max) {
      case r: h = (g - b) / d + (g < b ? 6 : 0); break;
      case g: h = (b - r) / d + 2; break;
      case b: h = (r - g) / d + 4; break;
    }
    h *= 60;
  }
  return [h, s, l];
}

/** Extract dominant vibrant hue from an artwork URL; falls back gracefully on CORS failure */
export async function extractAlbumPalette(
  artworkUrl: string | undefined,
  fallbackSeed: string
): Promise<AlbumPalette> {
  const fallback = getSeedPalette(fallbackSeed);
  if (!artworkUrl) return fallback;

  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    const timer = window.setTimeout(() => resolve(fallback), 2500);

    img.onload = () => {
      window.clearTimeout(timer);
      try {
        const size = 28;
        const canvas = document.createElement('canvas');
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext('2d', { willReadFrequently: true });
        if (!ctx) {
          resolve(fallback);
          return;
        }
        ctx.drawImage(img, 0, 0, size, size);
        const data = ctx.getImageData(0, 0, size, size).data;

        const bins = new Float32Array(36);
        for (let i = 0; i < data.length; i += 4) {
          const a = data[i + 3];
          if (a < 180) continue;
          const [h, s, l] = rgbToHsl(data[i], data[i + 1], data[i + 2]);
          if (l < 0.1 || l > 0.92 || s < 0.16) continue;
          const weight = s * (1 - Math.abs(l - 0.5) * 1.4);
          const bin = Math.floor(((h % 360) + 360) % 360 / 10) % 36;
          bins[bin] += Math.max(0.05, weight);
        }

        let bestBin = -1;
        let bestWeight = 0;
        for (let i = 0; i < bins.length; i++) {
          if (bins[i] > bestWeight) {
            bestWeight = bins[i];
            bestBin = i;
          }
        }
        if (bestBin < 0) {
          resolve(fallback);
          return;
        }
        resolve(buildPaletteFromHue(bestBin * 10 + 5));
      } catch {
        resolve(fallback);
      }
    };

    img.onerror = () => {
      window.clearTimeout(timer);
      resolve(fallback);
    };

    img.src = artworkUrl;
  });
}

export function paletteToCssVars(p: AlbumPalette): React.CSSProperties {
  return {
    ['--ap-primary' as string]: p.primary,
    ['--ap-on-primary' as string]: p.onPrimary,
    ['--ap-primary-container' as string]: p.primaryContainer,
    ['--ap-on-primary-container' as string]: p.onPrimaryContainer,
    ['--ap-secondary' as string]: p.secondary,
    ['--ap-tertiary' as string]: p.tertiary,
    ['--ap-surface' as string]: p.surface,
    ['--ap-surface-container' as string]: p.surfaceContainer,
    ['--ap-surface-container-high' as string]: p.surfaceContainerHigh,
    ['--ap-on-surface' as string]: p.onSurface,
    ['--ap-on-surface-variant' as string]: p.onSurfaceVariant,
    ['--ap-outline' as string]: p.outline,
    ['--ap-glow-1' as string]: p.glow1,
    ['--ap-glow-2' as string]: p.glow2,
    ['--ap-glow-3' as string]: p.glow3,
  };
}
