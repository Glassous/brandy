import React from 'react';

/**
 * Renders text that may start with a flag emoji, replacing the emoji with an
 * SVG image (served from /flags/<iso>.svg) so it displays on systems whose
 * fonts lack flag emoji (e.g. Windows).
 */
const RI_BASE = 0x1f1e6;

function flagCodeFromEmoji(text: string): { code: string; rest: string } | null {
  const chars = Array.from(text);
  if (chars[0]?.codePointAt(0) === 0x1f3f3) {
    return { code: 'other', rest: chars.slice(1).filter((c) => c !== '\uFE0F').join('').trimStart() };
  }
  const a = chars[0]?.codePointAt(0);
  const b = chars[1]?.codePointAt(0);
  if (a && b && a >= RI_BASE && a <= RI_BASE + 25 && b >= RI_BASE && b <= RI_BASE + 25) {
    const code = String.fromCharCode(97 + a - RI_BASE, 97 + b - RI_BASE);
    return { code, rest: chars.slice(2).join('').trimStart() };
  }
  return null;
}

export default function FlagText({ text }: { text: string }): React.ReactElement {
  const parsed = flagCodeFromEmoji(text);
  if (!parsed) return <>{text}</>;
  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
      <img
        src={`${import.meta.env.BASE_URL}flags/${parsed.code}.svg`}
        alt=""
        width={20}
        height={15}
        loading="lazy"
        style={{ width: 20, height: 15, objectFit: 'cover', borderRadius: 2, flexShrink: 0 }}
        onError={(e) => { (e.currentTarget as HTMLImageElement).style.visibility = 'hidden'; }}
      />
      <span>{parsed.rest}</span>
    </span>
  );
}
