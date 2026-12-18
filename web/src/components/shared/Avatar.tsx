import { useState, useEffect } from 'react';

interface AvatarProps {
  name: string;
  url?: string;
  size?: number;
  fontSize?: number;
}

export function Avatar({ name, url, size = 40, fontSize }: AvatarProps) {
  const [imgError, setImgError] = useState(false);

  useEffect(() => {
    setImgError(false);
  }, [url]);

  const hasAvatar = url && !imgError;

  // Deterministic tonal pairing so initial-letter avatars stay inside the M3
  // color system instead of falling back to arbitrary accent colors.
  const tones = [
    ['--md-sys-color-primary-container', '--md-sys-color-on-primary-container'],
    ['--md-sys-color-secondary-container', '--md-sys-color-on-secondary-container'],
    ['--md-sys-color-tertiary-container', '--md-sys-color-on-tertiary-container'],
  ];
  const hash = (name ?? '?').split('').reduce((acc, ch) => acc + ch.charCodeAt(0), 0);
  const [bgRole, fgRole] = tones[hash % tones.length];

  return (
    <div
      className="avatar"
      style={{
        width: size,
        height: size,
        fontSize: fontSize ?? size * 0.4,
        overflow: 'hidden',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        position: 'relative',
        flexShrink: 0,
        background: hasAvatar ? 'var(--md-sys-color-surface-container-high)' : `var(${bgRole})`,
        color: `var(${fgRole})`,
      }}
    >
      {hasAvatar ? (
        <img
          src={url}
          alt={name}
          onError={() => setImgError(true)}
          style={{
            width: '100%',
            height: '100%',
            objectFit: 'cover',
            display: 'block',
          }}
        />
      ) : (
        (name ?? '?').slice(0, 1).toUpperCase()
      )}
    </div>
  );
}
